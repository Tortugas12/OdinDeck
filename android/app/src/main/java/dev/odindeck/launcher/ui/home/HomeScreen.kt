package dev.odindeck.launcher.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.ui.HomeActions
import dev.odindeck.launcher.ui.apps.AppIconBadge
import dev.odindeck.launcher.ui.components.PlatformCard
import dev.odindeck.launcher.ui.components.SquareGameTile
import dev.odindeck.launcher.ui.motion.OdinDeckMotion
import dev.odindeck.launcher.ui.motion.consoleFocusRing

@Composable
fun HomeScreen(
    platforms: List<PlatformItem>,
    recentGames: List<GameItem>,
    installedApps: List<InstalledAppItem>,
    isSyncing: Boolean,
    actions: HomeActions,
    modifier: Modifier = Modifier,
) {
    val visibleApps = remember(installedApps) { InstalledAppsRepository.filterApps(installedApps, null) }
    val pinnedApps = remember(visibleApps) { visibleApps.filter { it.isPinned } }
    val gamesCount = remember(visibleApps) { visibleApps.count { it.category == AppCategory.GAME } }
    val emulatorsCount = remember(visibleApps) { visibleApps.count { it.category == AppCategory.EMULATOR } }
    val appsCount = remember(visibleApps) { visibleApps.count { it.category == AppCategory.APP } }
    val hasPcPlatform = remember(platforms) { platforms.any { it.sourceType == SourceType.PLAYNITE_PC } }

    var spotlightGame by remember(recentGames) { mutableStateOf(recentGames.firstOrNull()) }
    val activeSpotlight = spotlightGame ?: recentGames.firstOrNull()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "spotlight_stage") {
            if (activeSpotlight != null) {
                SpotlightQuickResumeBanner(
                    game = activeSpotlight,
                    onQuickResume = { actions.onQuickResumeGame(activeSpotlight) },
                    onOpenDetails = { actions.onOpenGame(activeSpotlight) },
                    onFocused = {
                        actions.onFocusGame(activeSpotlight)
                        actions.onFocusHero(activeSpotlight.effectiveHero ?: activeSpotlight.effectiveCover)
                    },
                )
            } else {
                WelcomeSpotlightBanner(
                    isSyncing = isSyncing,
                    onOpenSettings = actions.onOpenSettings,
                    onSyncNow = actions.onSyncNow,
                )
            }
        }

        if (recentGames.isNotEmpty()) {
            item(key = "continue_playing") {
                SectionHeaderRow(
                    title = "Continue Playing",
                    trailingActionLabel = if (isSyncing) "Syncing..." else "Sync Libraries",
                    onTrailingClick = actions.onSyncNow,
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(recentGames, key = { it.id }) { game ->
                        SquareGameTile(
                            game = game,
                            onClick = { actions.onQuickResumeGame(game) },
                            onFocused = {
                                spotlightGame = game
                                actions.onFocusGame(game)
                                actions.onFocusHero(game.effectiveHero ?: game.effectiveCover)
                            },
                            modifier = Modifier.width(142.dp),
                        )
                    }
                }
            }
        }

        item(key = "systems_and_folders") {
            SystemsAndFoldersRow(
                platforms = platforms,
                hasPcPlatform = hasPcPlatform,
                gamesCount = gamesCount,
                emulatorsCount = emulatorsCount,
                appsCount = appsCount,
                actions = actions,
            )
        }

        if (pinnedApps.isNotEmpty()) {
            item(key = "pinned_apps") {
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
private fun SpotlightQuickResumeBanner(
    game: GameItem,
    onQuickResume: () -> Unit,
    onOpenDetails: () -> Unit,
    onFocused: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth().height(206.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val artUrl = game.effectiveHero ?: game.effectiveCover
            if (!artUrl.isNullOrBlank()) {
                AsyncImage(
                    model = artUrl,
                    contentDescription = game.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.25f),
                                ),
                            ),
                        ),
            )
            Column(
                modifier = Modifier.fillMaxSize().padding(22.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                SpotlightMetadataHeader(game = game)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onQuickResume,
                        modifier = Modifier.onFocusChanged { if (it.isFocused) onFocused() },
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (game.isInstalled) "Quick Resume" else "Download / Install")
                    }
                    FilledTonalButton(
                        onClick = onOpenDetails,
                        modifier = Modifier.onFocusChanged { if (it.isFocused) onFocused() },
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Details & Options")
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotlightMetadataHeader(game: GameItem) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val lastPlayed = game.lastPlayedAt ?: 0L
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SpotlightPill(
                text = if (lastPlayed > 0L) "QUICK RESUME" else "READY TO PLAY",
                container = MaterialTheme.colorScheme.primaryContainer,
                content = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (game.playtimeSeconds > 0L) {
                SpotlightPill(
                    text = ParsingUtils.formatPlaytime(game.playtimeSeconds),
                    container = MaterialTheme.colorScheme.secondaryContainer,
                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            if (lastPlayed > 0L) {
                Text(
                    text = "Played ${ParsingUtils.formatRelativeTime(lastPlayed)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = game.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (game.raTotalCount > 0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LinearProgressIndicator(
                    progress = { (game.raEarnedCount.toFloat() / game.raTotalCount).coerceIn(0f, 1f) },
                    modifier = Modifier.width(140.dp),
                )
                Text(
                    text = "RA ${game.raEarnedCount}/${game.raTotalCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SpotlightPill(
    text: String,
    container: Color,
    content: Color,
) {
    Surface(shape = RoundedCornerShape(8.dp), color = container) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = content,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun WelcomeSpotlightBanner(
    isSyncing: Boolean,
    onOpenSettings: () -> Unit,
    onSyncNow: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(22.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Connect RomM, Local ROMs, or PC Streaming",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = "Pick your Base ROM Folder via Android SAF or pair RomM / Playnite in Settings to build your console library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onOpenSettings) { Text("Setup") }
                FilledTonalButton(onClick = onSyncNow) {
                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isSyncing) "Syncing..." else "Sync")
                }
            }
        }
    }
}

@Composable
private fun SystemsAndFoldersRow(
    platforms: List<PlatformItem>,
    hasPcPlatform: Boolean,
    gamesCount: Int,
    emulatorsCount: Int,
    appsCount: Int,
    actions: HomeActions,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionTitle("Systems, PC & Android Folders")
        if (hasPcPlatform) {
            FilledTonalButton(onClick = actions.onWakePc) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Wake PC (WoL)")
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(platforms, key = { it.id }) { platform ->
            PlatformCard(
                platform = platform,
                onClick = { actions.onOpenPlatform(platform) },
                onFocused = {
                    actions.onFocusGame(null)
                    actions.onFocusHero(null)
                },
            )
        }
        item(key = "folder_android_games") {
            AppFolderCard(
                title = "Android Games",
                subtitle = "$gamesCount installed",
                icon = Icons.Rounded.SportsEsports,
                accent = MaterialTheme.colorScheme.primary,
                onClick = { actions.onOpenAppsCategory(AppCategory.GAME) },
            )
        }
        item(key = "folder_emulators") {
            AppFolderCard(
                title = "Emulators",
                subtitle = "$emulatorsCount installed",
                icon = Icons.Rounded.Memory,
                accent = MaterialTheme.colorScheme.secondary,
                onClick = { actions.onOpenAppsCategory(AppCategory.EMULATOR) },
            )
        }
        item(key = "folder_android_apps") {
            AppFolderCard(
                title = "Android Apps",
                subtitle = "$appsCount installed",
                icon = Icons.Rounded.Apps,
                accent = MaterialTheme.colorScheme.tertiary,
                onClick = { actions.onOpenAppsCategory(AppCategory.APP) },
            )
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    trailingActionLabel: String,
    onTrailingClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionTitle(title)
        FilledTonalButton(onClick = onTrailingClick) {
            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(trailingActionLabel)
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
private fun AppFolderCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.045f else 1f,
        animationSpec = OdinDeckMotion.focusScaleSpring,
        label = "folder_scale",
    )
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        modifier =
            Modifier
                .width(184.dp)
                .height(148.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = 20.dp,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ).onFocusChanged { focused = it.isFocused }
                .focusable()
                .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(32.dp),
            )
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PinnedAppChip(
    app: InstalledAppItem,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier =
            Modifier
                .consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = 14.dp,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ).onFocusChanged { focused = it.isFocused }
                .focusable()
                .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconBadge(icon = app.icon, label = app.label, size = 24.dp)
            Spacer(Modifier.width(8.dp))
            Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        }
    }
}
