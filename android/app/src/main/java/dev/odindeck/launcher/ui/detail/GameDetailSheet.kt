package dev.odindeck.launcher.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.db.RetroAchievementEntity
import dev.odindeck.launcher.data.scraper.ArtworkCandidate
import dev.odindeck.launcher.data.scraper.ArtworkKind
import dev.odindeck.launcher.ui.GameDetailActions

@Composable
fun GameDetailScreen(
    game: GameItem,
    achievements: List<RetroAchievementEntity>,
    artworkCandidates: List<ArtworkCandidate>,
    actions: GameDetailActions,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(game.id) {
        if (game.raGameId != null) actions.onRefreshRa()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalIconButton(onClick = actions.onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text(game.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
            }
        }
        item { GameDetailHeroSection(game = game, actions = actions) }
        if (artworkCandidates.isNotEmpty()) {
            item { ArtworkPickerRow(artworkCandidates, actions.onSelectArtwork) }
        }
        if (achievements.isNotEmpty()) {
            item {
                Text(
                    text = "RetroAchievements (${game.raEarnedCount}/${game.raTotalCount})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(achievements.take(20), key = { it.key }) { ach -> AchievementRow(ach) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameDetailHeroSection(
    game: GameItem,
    actions: GameDetailActions,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
        Surface(shape = RoundedCornerShape(16.dp), modifier = Modifier.size(180.dp).aspectRatio(1f)) {
            AsyncImage(
                model = game.effectiveCover,
                contentDescription = game.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DetailMetadataBadges(game)
            game.summary?.takeIf { it.isNotBlank() }?.let { summary ->
                Text(summary, style = MaterialTheme.typography.bodyMedium, maxLines = 4)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = actions.onPrimaryAction) {
                    Icon(if (game.isInstalled) Icons.Rounded.PlayArrow else Icons.Rounded.CloudDownload, null)
                    Spacer(Modifier.width(6.dp))
                    Text(primaryButtonLabel(game))
                }
                if (game.isInstalled && game.sourceType == SourceType.ROMM) {
                    OutlinedButton(onClick = actions.onDeleteLocalRom) {
                        Icon(Icons.Rounded.Delete, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Delete Local ROM")
                    }
                }
                FilledTonalButton(onClick = actions.onToggleFavorite) {
                    Icon(Icons.Rounded.Favorite, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (game.isFavorite) "Favorited" else "Favorite")
                }
                FilledTonalButton(onClick = { actions.onSearchArtwork(ArtworkKind.SQUARE_COVER) }) {
                    Icon(Icons.Rounded.Image, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Change Cover")
                }
                OutlinedButton(onClick = actions.onToggleHidden) {
                    Text(if (game.isHidden) "Unhide" else "Hide")
                }
            }
        }
    }
}

@Composable
private fun ArtworkPickerRow(
    candidates: List<ArtworkCandidate>,
    onSelectArtwork: (ArtworkCandidate) -> Unit,
) {
    Column {
        Text("Select Square Cover Art", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(candidates, key = { it.url }) { candidate ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(112.dp).focusable().clickable { onSelectArtwork(candidate) },
                ) {
                    AsyncImage(
                        model = candidate.previewUrl,
                        contentDescription = candidate.source,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun AchievementRow(ach: RetroAchievementEntity) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = if (ach.isEarned) Color(0xFFFFD54F) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(ach.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                Text(ach.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("${ach.points} pts", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailMetadataBadges(game: GameItem) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Text(
                text = if (game.isInstalled) "Installed" else "Not Installed",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        if (game.playtimeSeconds > 0L) {
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    text = "Playtime: ${dev.odindeck.launcher.core.model.ParsingUtils.formatPlaytime(game.playtimeSeconds)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        game.lastPlayedAt?.takeIf { it > 0L }?.let { ts ->
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    text = "Last played ${dev.odindeck.launcher.core.model.ParsingUtils.formatRelativeTime(ts)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        if (game.playCount > 0) {
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    text = "${game.playCount} sessions",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Text(
                text = "Controller: ${game.controllerSupport.name}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        if (game.fileSizeBytes > 0L) {
            val mb = game.fileSizeBytes / (1024L * 1024L)
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    text = "$mb MB",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

private fun primaryButtonLabel(game: GameItem): String =
    when {
        game.sourceType == SourceType.PLAYNITE_PC && game.isInstalled -> "Launch via Artemis"
        game.sourceType == SourceType.PLAYNITE_PC && !game.isInstalled ->
            if (!game.steamAppId.isNullOrBlank()) "Install via Steam Big Picture" else "Install via Playnite"
        game.isInstalled -> "Play"
        else -> "Download ROM"
    }
