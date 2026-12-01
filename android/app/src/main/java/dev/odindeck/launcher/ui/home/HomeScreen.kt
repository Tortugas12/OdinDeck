package dev.odindeck.launcher.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.ui.HomeActions
import dev.odindeck.launcher.ui.HomeLibraryStats
import dev.odindeck.launcher.ui.apps.AppIconBadge
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.SquareGameTile
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing

@Composable
fun HomeScreen(
    recentGames: List<GameItem>,
    favoriteGames: List<GameItem>,
    installedApps: List<InstalledAppItem>,
    homeStats: HomeLibraryStats,
    isSyncing: Boolean,
    actions: HomeActions,
    modifier: Modifier = Modifier,
) {
    val visibleApps = remember(installedApps) { InstalledAppsRepository.filterApps(installedApps, null) }
    val pinnedApps = remember(visibleApps) { visibleApps.filter { it.isPinned } }
    val combinedStats = remember(homeStats, pinnedApps.size) { homeStats.copy(pinnedAppsCount = pinnedApps.size) }

    var spotlightGame by remember(recentGames) { mutableStateOf(recentGames.firstOrNull()) }
    val activeSpotlight = spotlightGame ?: recentGames.firstOrNull()
    val spotlightFocus = remember { FocusRequester() }
    RequestInitialFocus(focusRequester = spotlightFocus, key = activeSpotlight?.id ?: "empty", enabled = activeSpotlight != null)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = ConsoleScreenChrome.ScreenHorizontalPadding,
                end = ConsoleScreenChrome.ScreenHorizontalPadding,
                top = ConsoleScreenChrome.ScreenTopPadding,
                bottom = 24.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "spotlight_stage") {
            if (activeSpotlight != null) {
                SpotlightQuickResumeBanner(
                    game = activeSpotlight,
                    primaryFocusRequester = spotlightFocus,
                    onQuickResume = { actions.onQuickResumeGame(activeSpotlight) },
                    onOpenDetails = { actions.onOpenGame(activeSpotlight) },
                    onFocused = {
                        actions.onFocusGame(activeSpotlight)
                        actions.onFocusHero(activeSpotlight.effectiveHero ?: activeSpotlight.effectiveCover)
                    },
                )
            } else {
                ConsoleEmptyStateCard(
                    icon = Icons.Rounded.SportsEsports,
                    title = "Connect RomM, Local ROMs, or PC Streaming",
                    message =
                        "Pick your Base ROM Folder via Android SAF or pair RomM / Playnite in Settings " +
                            "to build your console library.",
                    primaryActionLabel = "Setup",
                    onPrimaryAction = actions.onOpenSettings,
                    secondaryActionLabel = if (isSyncing) "Syncing..." else "Sync",
                    onSecondaryAction = actions.onSyncNow,
                )
            }
        }

        item(key = "console_stats_bar") {
            ConsoleStatsBar(
                stats = combinedStats,
                isSyncing = isSyncing,
                onSyncNow = actions.onSyncNow,
            )
        }

        item(key = "favorites_section") {
            FavoritesHubSection(
                favoriteGames = favoriteGames,
                pinnedApps = pinnedApps,
                onOpenGame = actions.onOpenGame,
                onOpenQuickActions = actions.onOpenQuickActions,
                onFocusGame = { g ->
                    spotlightGame = g
                    actions.onFocusGame(g)
                    actions.onFocusHero(g.effectiveHero ?: g.effectiveCover)
                },
                onLaunchApp = actions.onLaunchApp,
            )
        }

        if (recentGames.size > 1) {
            item(key = "continue_playing") {
                SectionTitle("Continue Playing")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(recentGames, key = { it.id }) { game ->
                        SquareGameTile(
                            game = game,
                            onClick = { actions.onOpenGame(game) },
                            onLongClick = { actions.onOpenQuickActions(game) },
                            onFocused = {
                                spotlightGame = game
                                actions.onFocusGame(game)
                                actions.onFocusHero(game.effectiveHero ?: game.effectiveCover)
                            },
                            modifier = Modifier.width(138.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConsoleStatsBar(
    stats: HomeLibraryStats,
    isSyncing: Boolean,
    onSyncNow: () -> Unit,
) {
    val playtimeText =
        if (stats.totalPlaytimeSeconds > 0L) {
            ParsingUtils.formatPlaytime(stats.totalPlaytimeSeconds)
        } else {
            "0m"
        }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionTitle("Library Overview")
            FilledTonalButton(onClick = onSyncNow) {
                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isSyncing) "Syncing..." else "Sync Libraries")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatTile(
                label = "Total Playtime",
                value = playtimeText,
                icon = Icons.Rounded.Schedule,
                accent = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = "Installed Games",
                value = stats.installedCount.toString(),
                icon = Icons.Rounded.DownloadDone,
                accent = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = "Total Library",
                value = stats.totalGamesCount.toString(),
                icon = Icons.Rounded.SportsEsports,
                accent = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = "Favorites",
                value = stats.totalFavoritesCount.toString(),
                icon = Icons.Rounded.Favorite,
                accent = Color(0xFFFF5C8A),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
            Column {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FavoritesHubSection(
    favoriteGames: List<GameItem>,
    pinnedApps: List<InstalledAppItem>,
    onOpenGame: (GameItem) -> Unit,
    onOpenQuickActions: (GameItem) -> Unit,
    onFocusGame: (GameItem) -> Unit,
    onLaunchApp: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Favorites")
        if (favoriteGames.isEmpty() && pinnedApps.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Star any game (X → Favorite) or pin any app in Apps to keep it here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                )
            }
        } else {
            if (favoriteGames.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(favoriteGames, key = { it.id }) { game ->
                        SquareGameTile(
                            game = game,
                            onClick = { onOpenGame(game) },
                            onLongClick = { onOpenQuickActions(game) },
                            onFocused = { onFocusGame(game) },
                            modifier = Modifier.width(142.dp),
                        )
                    }
                }
            }
            if (pinnedApps.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(pinnedApps, key = { it.packageName }) { app ->
                        PinnedAppChip(app = app, onClick = { onLaunchApp(app.packageName) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotlightQuickResumeBanner(
    game: GameItem,
    primaryFocusRequester: FocusRequester,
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
                        modifier =
                            Modifier
                                .focusRequester(primaryFocusRequester)
                                .onFocusChanged { if (it.isFocused) onFocused() },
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
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun PinnedAppChip(
    app: InstalledAppItem,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        modifier =
            Modifier
                .consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = ConsoleScreenChrome.CardCornerRadius,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ).consoleClickable(
                    interactionSource = interactionSource,
                    onClick = onClick,
                ),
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
