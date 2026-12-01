package dev.odindeck.launcher.ui.streaming

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.ui.StreamingActions
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleHeaderIconButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.SquareGameTile
import dev.odindeck.launcher.ui.components.UnifiedFilterBar
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.theme.LocalThemePack

private const val STREAMING_SCREEN_KEY = "tab:STREAMING"

@Composable
fun StreamingScreen(
    isConfigured: Boolean,
    pcPlatform: PlatformItem?,
    games: List<GameItem>,
    filter: FilterState,
    showFilterBar: Boolean,
    actions: StreamingActions,
    modifier: Modifier = Modifier,
    onOpenQuickActions: ((GameItem) -> Unit)? = null,
    activeFilterEditingFieldKey: String? = null,
    onFilterEditingFieldChange: ((String?) -> Unit)? = null,
) {
    val isConnected = isConfigured || pcPlatform != null || games.isNotEmpty()
    if (!isConnected) {
        ConsoleEmptyStateCard(
            icon = Icons.Rounded.Computer,
            title = "Connect PC Streaming",
            message =
                "Stream your PC game library over LAN with Apollo, Artemis, and the Playnite Bridge plugin. " +
                    "Configure your PC IP, Wake-on-LAN MAC, and Playnite Bridge token to browse and launch PC titles here.",
            primaryActionLabel = "Open Streaming Settings",
            onPrimaryAction = actions.onOpenStreamingSettings,
            modifier = modifier.padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding),
        )
        return
    }

    val hostOnline = pcPlatform?.isPcHostOnline == true
    val statusText = if (hostOnline) "Host Online" else "Ready"
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                .padding(top = ConsoleScreenChrome.ScreenTopPadding),
    ) {
        ConsoleTabHeader(
            title = "Streaming",
            subtitle = "$statusText • ${games.count { it.isInstalled }} installed • ${games.size} shown • Playnite + Apollo",
            trailingContent = {
                FilledTonalButton(
                    onClick = actions.onWakePc,
                    modifier = Modifier.focusProperties { canFocus = false },
                ) {
                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Wake PC")
                }
                ConsoleHeaderIconButton(Icons.Rounded.FilterList, "Filter & Sort", actions.onToggleFilterBar)
                ConsoleHeaderIconButton(Icons.Rounded.Sync, "Sync PC Library", actions.onSyncNow)
                ConsoleHeaderIconButton(Icons.Rounded.Settings, "Streaming Settings", actions.onOpenStreamingSettings)
            },
        )

        AnimatedVisibility(visible = showFilterBar) {
            Column {
                Spacer(Modifier.height(10.dp))
                UnifiedFilterBar(
                    filter = filter,
                    onFilterChange = actions.onFilterChange,
                    activeEditingFieldKey = activeFilterEditingFieldKey,
                    onRequestEditField = onFilterEditingFieldChange,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        if (games.isEmpty()) {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.Computer,
                title = "No PC Streaming Games",
                message = "Your PC streaming host is configured, but no games have been synced yet.",
                primaryActionLabel = "Sync PC Library",
                onPrimaryAction = actions.onSyncNow,
                secondaryActionLabel = "Streaming Settings",
                onSecondaryAction = actions.onOpenStreamingSettings,
            )
        } else {
            StreamingGamesGrid(
                games = games,
                onOpenGame = actions.onOpenGame,
                onFocusGame = actions.onFocusGame,
                onOpenQuickActions = onOpenQuickActions,
            )
        }
    }
}

@Composable
private fun StreamingGamesGrid(
    games: List<GameItem>,
    onOpenGame: (GameItem) -> Unit,
    onFocusGame: (GameItem) -> Unit,
    onOpenQuickActions: ((GameItem) -> Unit)?,
) {
    val pack = LocalThemePack.current
    val focusMemory = LocalFocusMemoryStore.current
    val saved = remember { focusMemory.get(STREAMING_SCREEN_KEY) }
    val gridState =
        rememberLazyGridState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    DisposableEffect(gridState) {
        onDispose {
            focusMemory.recordScroll(
                STREAMING_SCREEN_KEY,
                gridState.firstVisibleItemIndex,
                gridState.firstVisibleItemScrollOffset,
            )
        }
    }
    val targetIndex = remember(games) { focusMemory.resolveTargetIndex(STREAMING_SCREEN_KEY, games.map { it.id }) }
    val initialFocus = remember { FocusRequester() }
    RequestInitialFocus(focusRequester = initialFocus, key = games.size, enabled = games.isNotEmpty())

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(pack.gridColumns),
        contentPadding = ConsoleScreenChrome.ListBottomPadding,
        horizontalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        verticalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(games, key = { _, g -> g.id }) { index, game ->
            SquareGameTile(
                game = game,
                onClick = { onOpenGame(game) },
                onFocused = {
                    focusMemory.recordFocus(STREAMING_SCREEN_KEY, game.id)
                    onFocusGame(game)
                },
                onLongClick = onOpenQuickActions?.let { cb -> { cb(game) } },
                focusRequester = if (index == targetIndex) initialFocus else null,
                modifier = Modifier.animateItem(),
            )
        }
    }
}
