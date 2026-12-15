package dev.odindeck.launcher.ui.companion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness3
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.core.display.CompanionCommand
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton

@Composable
fun CompanionBrowsingInspector(
    game: GameItem?,
    isDimmed: Boolean,
    onCommand: (CompanionCommand) -> Unit,
    modifier: Modifier = Modifier,
    onOpenAppDrawer: () -> Unit = {},
    showStandaloneChrome: Boolean = true,
) {
    Surface(
        color = Color.Black,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxSize().focusProperties { canFocus = false },
    ) {
        if (game == null) {
            CompanionEmptyInspector(
                isDimmed = isDimmed,
                onCommand = onCommand,
                onOpenAppDrawer = onOpenAppDrawer,
                showStandaloneChrome = showStandaloneChrome,
            )
        } else {
            CompanionPopulatedInspector(
                game = game,
                isDimmed = isDimmed,
                onCommand = onCommand,
                onOpenAppDrawer = onOpenAppDrawer,
                showStandaloneChrome = showStandaloneChrome,
            )
        }
    }
}

@Composable
private fun CompanionEmptyInspector(
    isDimmed: Boolean,
    onCommand: (CompanionCommand) -> Unit,
    onOpenAppDrawer: () -> Unit = {},
    showStandaloneChrome: Boolean = true,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(18.dp),
        verticalArrangement = if (showStandaloneChrome) Arrangement.SpaceBetween else Arrangement.Center,
    ) {
        if (showStandaloneChrome) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${BrandConfig.appName} Companion",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                CompanionPowerPills(isDimmed = isDimmed, onCommand = onCommand)
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SportsEsports,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp),
            )
            Text(
                text = "Live Game Inspector",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Highlight any game on the top screen to view artwork, playtime, RetroAchievements, and 1-tap actions.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (showStandaloneChrome) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                CompanionAppsButton(onClick = onOpenAppDrawer)
            }
        }
    }
}

@Composable
private fun CompanionPopulatedInspector(
    game: GameItem,
    isDimmed: Boolean,
    onCommand: (CompanionCommand) -> Unit,
    onOpenAppDrawer: () -> Unit = {},
    showStandaloneChrome: Boolean = true,
) {
    val (platformName, platformAbbr) = PlatformCanonicalizer.displayNameAndAbbreviation(game.platformSlug)
    Column(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BrowsingHeroHeader(
            game = game,
            platformName = platformName,
            platformAbbr = platformAbbr,
            isDimmed = isDimmed,
            onCommand = onCommand,
            showStandaloneChrome = showStandaloneChrome,
        )
        BrowsingRaAndSynopsis(game = game, modifier = Modifier.weight(1f))
        BrowsingActionRow(
            game = game,
            onCommand = onCommand,
            onOpenAppDrawer = onOpenAppDrawer,
            showStandaloneChrome = showStandaloneChrome,
        )
    }
}

@Composable
private fun BrowsingHeroHeader(
    game: GameItem,
    platformName: String,
    platformAbbr: String,
    isDimmed: Boolean,
    onCommand: (CompanionCommand) -> Unit,
    showStandaloneChrome: Boolean = true,
) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(ConsoleScreenChrome.TileCornerRadius))
                .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        val artwork = game.effectiveHero ?: game.effectiveCover
        if (!artwork.isNullOrBlank()) {
            AsyncImage(
                model = artwork,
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
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.28f), Color.Black.copy(alpha = 0.88f)),
                        ),
                    ),
        )
        if (showStandaloneChrome) {
            Box(modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)) {
                CompanionPowerPills(isDimmed = isDimmed, onCommand = onCommand)
            }
        }
        Column(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompanionBadgePill(text = platformAbbr, containerColor = MaterialTheme.colorScheme.primary)
                if (game.playtimeSeconds > 0L) {
                    CompanionBadgePill(
                        text = ParsingUtils.formatPlaytime(game.playtimeSeconds),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    )
                }
            }
            Text(
                text = game.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = platformName,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BrowsingRaAndSynopsis(
    game: GameItem,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (game.raTotalCount > 0) {
                val fraction = (game.raEarnedCount.toFloat() / game.raTotalCount.toFloat()).coerceIn(0f, 1f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "RetroAchievements",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${game.raEarnedCount} / ${game.raTotalCount}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold,
                    )
                }
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            }
            Text(
                text = game.summary?.takeIf { it.isNotBlank() } ?: "No synopsis available for this title yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BrowsingActionRow(
    game: GameItem,
    onCommand: (CompanionCommand) -> Unit,
    onOpenAppDrawer: () -> Unit = {},
    showStandaloneChrome: Boolean = true,
) {
    val canLaunchDirectly = game.isInstalled || game.sourceType == SourceType.PLAYNITE_PC
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ConsoleButton(
            onClick = { onCommand(CompanionCommand.LaunchOrDownload(game.id)) },
            modifier = Modifier.weight(1.2f),
        ) {
            Icon(
                imageVector = if (canLaunchDirectly) Icons.Rounded.PlayArrow else Icons.Rounded.CloudDownload,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(if (canLaunchDirectly) "Launch" else "Download", maxLines = 1, softWrap = false)
        }
        ConsoleOutlinedButton(
            onClick = { onCommand(CompanionCommand.ToggleFavorite(game.id)) },
            modifier = Modifier.weight(0.95f),
        ) {
            Icon(
                imageVector = if (game.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = null,
                tint = if (game.isFavorite) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(if (game.isFavorite) "Favorited" else "Favorite", maxLines = 1, softWrap = false)
        }
        ConsoleTonalButton(
            onClick = { onCommand(CompanionCommand.CycleBacklogStatus(game.id)) },
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = if (game.completionStatus.label == "None") "Backlog" else game.completionStatus.label,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showStandaloneChrome) {
            CompanionAppsButton(onClick = onOpenAppDrawer)
        }
    }
}

@Composable
internal fun CompanionPowerPills(
    isDimmed: Boolean,
    onCommand: (CompanionCommand) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ConsoleTonalButton(onClick = { onCommand(CompanionCommand.ToggleDim) }) {
            Icon(Icons.Rounded.Brightness6, contentDescription = "Dim", modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (isDimmed) "Bright" else "Dim", maxLines = 1, softWrap = false)
        }
        ConsoleOutlinedButton(onClick = { onCommand(CompanionCommand.ToggleBlackout) }) {
            Icon(Icons.Rounded.Brightness3, contentDescription = "Blackout", modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("Off", maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun CompanionBadgePill(
    text: String,
    containerColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor.copy(alpha = 0.90f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
