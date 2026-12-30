package dev.odindeck.launcher.ui.companion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.core.display.CompanionCommand
import dev.odindeck.launcher.core.display.CompanionMediaInspectorState
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import java.util.Locale

@Composable
fun CompanionBrowsingInspector(
    game: GameItem?,
    isDimmed: Boolean,
    onCommand: (CompanionCommand) -> Unit,
    modifier: Modifier = Modifier,
    focusedMedia: CompanionMediaInspectorState? = null,
    onOpenAppDrawer: () -> Unit = {},
    showStandaloneChrome: Boolean = true,
) {
    Surface(
        color = Color.Black,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxSize().focusProperties { canFocus = false },
    ) {
        when {
            focusedMedia != null ->
                CompanionMediaPopulatedInspector(
                    media = focusedMedia,
                    isDimmed = isDimmed,
                    onCommand = onCommand,
                    showStandaloneChrome = showStandaloneChrome,
                )
            game != null ->
                CompanionPopulatedInspector(
                    game = game,
                    isDimmed = isDimmed,
                    onCommand = onCommand,
                    onOpenAppDrawer = onOpenAppDrawer,
                    showStandaloneChrome = showStandaloneChrome,
                )
            else ->
                CompanionEmptyInspector(
                    isDimmed = isDimmed,
                    onCommand = onCommand,
                    onOpenAppDrawer = onOpenAppDrawer,
                    showStandaloneChrome = showStandaloneChrome,
                )
        }
    }
}

internal data class CompanionMediaDisplaySummary(
    val title: String,
    val subtitle: String,
    val heroImageUrl: String?,
    val metadataPills: List<String>,
    val overview: String,
    val episodeBadge: String?,
)

internal fun buildCompanionMediaDisplaySummary(media: CompanionMediaInspectorState): CompanionMediaDisplaySummary {
    val item = media.item
    val episode = media.focusedEpisode?.takeIf { item.type == JellyfinMediaType.SERIES }
    val subtitle = buildCompanionMediaSubtitle(item.type, media.isStreaming, media.isLocal)
    val displayItem: JellyfinMediaItem = episode ?: item
    return CompanionMediaDisplaySummary(
        title = episode?.title ?: item.title,
        subtitle = if (episode != null) "${item.title} · $subtitle" else subtitle,
        heroImageUrl = episode?.backdropImageUrl ?: item.backdropImageUrl ?: item.primaryImageUrl,
        metadataPills = buildCompanionMediaPills(displayItem, item.genres),
        overview = episode?.overview?.takeIf { it.isNotBlank() } ?: item.overview,
        episodeBadge = episode?.let(::formatEpisodeBadge),
    )
}

private fun buildCompanionMediaSubtitle(
    type: JellyfinMediaType,
    isStreaming: Boolean,
    isLocal: Boolean,
): String {
    val typeLabel =
        when (type) {
            JellyfinMediaType.SERIES -> "TV Series"
            JellyfinMediaType.EPISODE -> "Episode"
            else -> "Movie"
        }
    val sources =
        buildList {
            if (isStreaming) add("Jellyfin")
            if (isLocal) add("Local")
        }.joinToString(" · ")
    return listOfNotNull(typeLabel, sources.takeIf { it.isNotBlank() }).joinToString(" · ")
}

private fun formatEpisodeBadge(episode: JellyfinMediaItem): String {
    val seasonPart = episode.seasonNumber?.let { "S$it" }.orEmpty()
    val episodePart = episode.episodeNumber?.let { "E$it" }.orEmpty()
    return "$seasonPart$episodePart".ifBlank { "Episode" }
}

private fun buildCompanionMediaPills(
    displayItem: JellyfinMediaItem,
    genres: List<String>,
): List<String> =
    buildList {
        displayItem.year?.let { add(it.toString()) }
        if (displayItem.runtimeMs > 0L) add(formatCompanionRuntime(displayItem.runtimeMs))
        displayItem.communityRating?.let { add(String.format(Locale.US, "★ %.1f", it)) }
        genres.take(2).forEach { add(it) }
    }

private fun formatCompanionRuntime(runtimeMs: Long): String {
    val mins = (runtimeMs / 60_000L).coerceAtLeast(1L)
    val hours = mins / 60L
    val rem = mins % 60L
    return if (hours > 0L) "${hours}h ${rem}m" else "${rem}m"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompanionMediaPopulatedInspector(
    media: CompanionMediaInspectorState,
    isDimmed: Boolean,
    onCommand: (CompanionCommand) -> Unit,
    showStandaloneChrome: Boolean = true,
) {
    val summary = buildCompanionMediaDisplaySummary(media)
    Column(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 148.dp)
                    .clip(RoundedCornerShape(ConsoleScreenChrome.TileCornerRadius))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
        ) {
            if (!summary.heroImageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = summary.heroImageUrl,
                    contentDescription = summary.title,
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
                                colors = listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.9f)),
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
                summary.episodeBadge?.let { badge ->
                    CompanionBadgePill(text = badge, containerColor = MaterialTheme.colorScheme.primary)
                }
                Text(
                    text = summary.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = summary.subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (summary.metadataPills.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                summary.metadataPills.forEach { pill ->
                    CompanionBadgePill(
                        text = pill,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    )
                }
            }
        }
        if (summary.overview.isNotBlank()) {
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text(
                    text = summary.overview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
                    text = stringResource(R.string.ui_companion, BrandConfig.appName),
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
                text = stringResource(R.string.ui_live_game_inspector),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.ui_highlight_any_game_on_the_top_screen_to),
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
                .heightIn(min = 148.dp)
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
                        text = stringResource(R.string.ui_retroachievements),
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
                text = game.summary?.takeIf { it.isNotBlank() } ?: stringResource(R.string.ui_no_synopsis_available_for_this_title_yet),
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
    val actionPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ConsoleButton(
            onClick = { onCommand(CompanionCommand.LaunchOrDownload(game.id)) },
            contentPadding = actionPadding,
            modifier = Modifier.weight(1.2f),
        ) {
            Icon(
                imageVector = if (canLaunchDirectly) Icons.Rounded.PlayArrow else Icons.Rounded.CloudDownload,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (canLaunchDirectly) stringResource(R.string.ui_launch) else stringResource(R.string.ui_download),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ConsoleOutlinedButton(
            onClick = { onCommand(CompanionCommand.ToggleFavorite(game.id)) },
            contentPadding = actionPadding,
            modifier = Modifier.weight(0.95f),
        ) {
            Icon(
                imageVector = if (game.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = null,
                tint = if (game.isFavorite) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (game.isFavorite) stringResource(R.string.ui_favorited) else stringResource(R.string.ui_favorite),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ConsoleTonalButton(
            onClick = { onCommand(CompanionCommand.CycleBacklogStatus(game.id)) },
            contentPadding = actionPadding,
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = if (game.completionStatus.label == "None") stringResource(R.string.ui_backlog) else game.completionStatus.label,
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
    val pillPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ConsoleTonalButton(
            onClick = { onCommand(CompanionCommand.ToggleDim) },
            contentPadding = pillPadding,
        ) {
            Icon(Icons.Rounded.Brightness6, contentDescription = stringResource(R.string.ui_dim), modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (isDimmed) stringResource(R.string.ui_bright) else stringResource(R.string.ui_dim), maxLines = 1, softWrap = false)
        }
        ConsoleOutlinedButton(
            onClick = { onCommand(CompanionCommand.ToggleBlackout) },
            contentPadding = pillPadding,
        ) {
            Icon(Icons.Rounded.Brightness3, contentDescription = stringResource(R.string.ui_blackout), modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.ui_off), maxLines = 1, softWrap = false)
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
