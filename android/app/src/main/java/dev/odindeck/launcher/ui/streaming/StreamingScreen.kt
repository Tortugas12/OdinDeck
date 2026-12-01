package dev.odindeck.launcher.ui.streaming

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.ui.StreamingActions
import dev.odindeck.launcher.ui.components.SquareGameTile
import dev.odindeck.launcher.ui.components.UnifiedFilterBar
import dev.odindeck.launcher.ui.theme.LocalThemePack

@Composable
fun StreamingScreen(
    isConfigured: Boolean,
    pcPlatform: PlatformItem?,
    games: List<GameItem>,
    filter: FilterState,
    showFilterBar: Boolean,
    actions: StreamingActions,
    modifier: Modifier = Modifier,
) {
    val isConnected = isConfigured || pcPlatform != null || games.isNotEmpty()
    if (!isConnected) {
        StreamingSetupCard(
            onOpenStreamingSettings = actions.onOpenStreamingSettings,
            modifier = modifier,
        )
        return
    }

    val pack = LocalThemePack.current
    val hostOnline = pcPlatform?.isPcHostOnline == true
    Column(modifier = modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp)) {
        StreamingHeader(
            hostOnline = hostOnline,
            gameCount = games.size,
            installedCount = games.count { it.isInstalled },
            onWakePc = actions.onWakePc,
            onToggleFilterBar = actions.onToggleFilterBar,
            onSyncNow = actions.onSyncNow,
            onOpenStreamingSettings = actions.onOpenStreamingSettings,
        )

        AnimatedVisibility(visible = showFilterBar) {
            Column {
                Spacer(Modifier.height(10.dp))
                UnifiedFilterBar(filter = filter, onFilterChange = actions.onFilterChange)
            }
        }

        Spacer(Modifier.height(14.dp))

        if (games.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "No PC streaming games synced yet.",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = actions.onSyncNow) { Text("Sync PC Library") }
                        FilledTonalButton(onClick = actions.onOpenStreamingSettings) { Text("Streaming Settings") }
                    }
                }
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
                        onClick = { actions.onOpenGame(game) },
                        onFocused = { actions.onFocusGame(game) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

@Composable
private fun StreamingHeader(
    hostOnline: Boolean,
    gameCount: Int,
    installedCount: Int,
    onWakePc: () -> Unit,
    onToggleFilterBar: () -> Unit,
    onSyncNow: () -> Unit,
    onOpenStreamingSettings: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                imageVector = Icons.Rounded.Computer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "PC Streaming",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (hostOnline) "HOST ONLINE" else "READY",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (hostOnline) Color(0xFF34D399) else MaterialTheme.colorScheme.secondary,
                    )
                }
                Text(
                    text = "$installedCount installed • $gameCount shown • Playnite + Apollo",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = onWakePc) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Wake PC")
            }
            FilledTonalIconButton(onClick = onToggleFilterBar) {
                Icon(Icons.Rounded.FilterList, contentDescription = "Filter & Sort")
            }
            FilledTonalIconButton(onClick = onSyncNow) {
                Icon(Icons.Rounded.Sync, contentDescription = "Sync PC Library")
            }
            FilledTonalIconButton(onClick = onOpenStreamingSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = "Streaming Settings")
            }
        }
    }
}

@Composable
private fun StreamingSetupCard(
    onOpenStreamingSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Computer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    text = "Connect PC Streaming",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text =
                        "Stream your PC game library over LAN with Apollo, Artemis, and the Playnite Bridge plugin. " +
                            "Configure your PC IP, Wake-on-LAN MAC, and Playnite Bridge token to browse and launch PC titles here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Button(onClick = onOpenStreamingSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Open Streaming Settings")
                }
            }
        }
    }
}
