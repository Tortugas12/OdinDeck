package dev.odindeck.launcher.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.ui.components.SquareGameTile
import dev.odindeck.launcher.ui.components.UnifiedFilterBar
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
) {
    val pack = LocalThemePack.current
    val subtitle =
        if (platform == null) {
            "${games.count { it.isInstalled }} installed • ${games.size} shown • RomM, Local & Streaming"
        } else {
            "${games.count { it.isInstalled }} installed • ${games.size} shown"
        }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (showBackButton) {
                    FilledTonalIconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
                if (platform != null) {
                    SystemIconBadge(
                        slug = platform.fsSlug.ifBlank { platform.slug },
                        customIconPath = platform.customIconPath,
                        size = 40.dp,
                    )
                }
                Column {
                    Text(
                        text = platform?.name ?: "All Games",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(onClick = onToggleFilterBar) {
                    Icon(Icons.Rounded.FilterList, contentDescription = "Filter & Sort")
                }
                FilledTonalIconButton(onClick = onSyncNow) {
                    Icon(Icons.Rounded.Sync, contentDescription = "Sync")
                }
            }
        }

        AnimatedVisibility(visible = showFilterBar) {
            Column {
                Spacer(Modifier.height(10.dp))
                UnifiedFilterBar(filter = filter, onFilterChange = onFilterChange)
            }
        }

        Spacer(Modifier.height(14.dp))

        if (games.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No games match the current filter.",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(pack.gridColumns),
                contentPadding = PaddingValues(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(games, key = { it.id }) { game ->
                    SquareGameTile(
                        game = game,
                        onClick = { onOpenGame(game) },
                        onFocused = { onFocusGame(game) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}
