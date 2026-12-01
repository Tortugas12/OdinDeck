package dev.odindeck.launcher.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.ui.HomeActions
import dev.odindeck.launcher.ui.components.PlatformCard
import dev.odindeck.launcher.ui.components.SquareGameTile

@Composable
fun HomeScreen(
    platforms: List<PlatformItem>,
    recentGames: List<GameItem>,
    pinnedApps: List<InstalledAppItem>,
    isSyncing: Boolean,
    actions: HomeActions,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            HomeTopBar(
                isSyncing = isSyncing,
                hasPcPlatform = platforms.any { it.sourceType == SourceType.PLAYNITE_PC },
                actions = actions,
            )
        }

        item {
            SectionTitle("Systems & PC Streaming")
            Spacer(Modifier.height(10.dp))
            if (platforms.isEmpty()) {
                EmptyLibraryBanner(onOpenSettings = actions.onOpenSettings, onSyncNow = actions.onSyncNow)
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(platforms, key = { it.id }) { platform ->
                        PlatformCard(
                            platform = platform,
                            onClick = { actions.onOpenPlatform(platform) },
                            onFocused = { actions.onFocusHero(null) },
                        )
                    }
                    item(key = "android_apps_card") {
                        AndroidAppsShortcutCard(onClick = actions.onOpenAppsDrawer)
                    }
                }
            }
        }

        if (recentGames.isNotEmpty()) {
            item {
                SectionTitle("Continue Playing")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(recentGames, key = { it.id }) { game ->
                        SquareGameTile(
                            game = game,
                            onClick = { actions.onOpenGame(game) },
                            onFocused = { actions.onFocusHero(game.effectiveHero ?: game.effectiveCover) },
                            modifier = Modifier.width(142.dp),
                        )
                    }
                }
            }
        }

        if (pinnedApps.isNotEmpty()) {
            item {
                SectionTitle("Pinned Android Apps")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(pinnedApps, key = { it.packageName }) { app ->
                        PinnedAppChip(app = app, onClick = { actions.onLaunchApp(app.packageName) })
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeTopBar(
    isSyncing: Boolean,
    hasPcPlatform: Boolean,
    actions: HomeActions,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(
                text = BrandConfig.appName,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = if (isSyncing) "Syncing libraries..." else "Gamepad-First Handheld Launcher",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasPcPlatform) {
                FilledTonalIconButton(onClick = actions.onWakePc) {
                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "Wake PC (WoL)")
                }
            }
            FilledTonalIconButton(onClick = actions.onSyncNow) {
                Icon(Icons.Rounded.Sync, contentDescription = "Sync Libraries")
            }
            FilledTonalIconButton(onClick = actions.onOpenDownloads) {
                Icon(Icons.Rounded.Download, contentDescription = "Downloads")
            }
            FilledTonalIconButton(onClick = actions.onOpenAppsDrawer) {
                Icon(Icons.Rounded.Apps, contentDescription = "Android Apps")
            }
            FilledTonalIconButton(onClick = actions.onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = "Settings")
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun EmptyLibraryBanner(
    onOpenSettings: () -> Unit,
    onSyncNow: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Connect RomM or Playnite PC", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Pair your RomM server or Apollo + Playnite Bridge in Settings to populate your systems.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onOpenSettings) { Text("Setup") }
                Button(onClick = onSyncNow) { Text("Sync") }
            }
        }
    }
}

@Composable
private fun AndroidAppsShortcutCard(onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.88f),
        modifier =
            Modifier
                .width(180.dp)
                .height(148.dp)
                .focusable()
                .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(
                imageVector = Icons.Rounded.Apps,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(32.dp),
            )
            Column {
                Text("Android Apps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("All installed apps", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PinnedAppChip(
    app: InstalledAppItem,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        modifier = Modifier.focusable().clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        }
    }
}
