package dev.odindeck.launcher.ui.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.NextAchievementTarget
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.StatsDashboardSnapshot
import dev.odindeck.launcher.core.model.SystemPlaytimeEntry
import dev.odindeck.launcher.data.db.PlaySessionEntity
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.scrollToTopOnFocus
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.systems.SystemIconBadge
import dev.odindeck.launcher.ui.theme.LocalOdinSemanticColors
import kotlinx.coroutines.launch

internal fun formatStatsDashboardSubtitle(
    totalGames: Int,
    totalPlaytimeSeconds: Long,
): String {
    val playtimePart =
        if (totalPlaytimeSeconds > 0L) {
            "${ParsingUtils.formatPlaytime(totalPlaytimeSeconds)} played"
        } else {
            "No playtime yet"
        }
    return "$totalGames games tracked • $playtimePart"
}

@Composable
fun StatsDashboardScreen(
    snapshot: StatsDashboardSnapshot,
    onOpenGame: (GameItem) -> Unit,
    onSyncNow: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSystem: (String) -> Unit = {},
    recentSessions: List<PlaySessionEntity> = emptyList(),
    gameTitlesById: Map<String, String> = emptyMap(),
) {
    val primaryFocus = remember { FocusRequester() }
    val hasInitialFocusTarget = snapshot.nextAchievementTarget != null || snapshot.systemPlaytime.isNotEmpty()
    if (hasInitialFocusTarget) {
        RequestInitialFocus(focusRequester = primaryFocus, key = "stats_dashboard")
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                .padding(top = ConsoleScreenChrome.ScreenTopPadding),
    ) {
        ConsoleTabHeader(
            title = stringResource(R.string.ui_playtime_achievements),
            subtitle = formatStatsDashboardSubtitle(snapshot.totalGames, snapshot.totalPlaytimeSeconds),
            onBack = onBack,
        )
        Spacer(Modifier.height(10.dp))

        if (snapshot.totalGames == 0) {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.SportsEsports,
                title = stringResource(R.string.ui_no_activity_yet),
                message = stringResource(R.string.ui_sync_your_libraries_or_play_a_game_to),
                primaryActionLabel = stringResource(R.string.ui_sync_libraries),
                onPrimaryAction = onSyncNow,
            )
            return
        }

        StatsDashboardContentList(
            snapshot = snapshot,
            primaryFocus = primaryFocus,
            recentSessions = recentSessions,
            gameTitlesById = gameTitlesById,
            onOpenGame = onOpenGame,
            onOpenSystem = onOpenSystem,
        )
    }
}

@Composable
private fun StatsDashboardContentList(
    snapshot: StatsDashboardSnapshot,
    primaryFocus: FocusRequester,
    recentSessions: List<PlaySessionEntity>,
    gameTitlesById: Map<String, String>,
    onOpenGame: (GameItem) -> Unit,
    onOpenSystem: (String) -> Unit,
) {
    val maxPlaytime =
        remember(snapshot.systemPlaytime) {
            snapshot.systemPlaytime.maxOfOrNull { it.playtimeSeconds }?.coerceAtLeast(1L) ?: 1L
        }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val topScrollMod =
        Modifier.scrollToTopOnFocus(
            isScrolledPastTop = {
                shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            },
            onScrollToTop = { coroutineScope.launch { listState.animateScrollToItem(0) } },
        )
    LazyColumn(
        state = listState,
        contentPadding = ConsoleScreenChrome.ListContentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "stats_summary", contentType = "stats_summary") { StatsSummaryGrid(snapshot) }
        snapshot.nextAchievementTarget?.let { target ->
            item(key = "stats_next_ra", contentType = "stats_next_ra") {
                Box(modifier = topScrollMod) {
                    NextAchievementChaseCard(
                        target = target,
                        focusRequester = primaryFocus,
                        onOpenGame = { onOpenGame(target.game) },
                    )
                }
            }
        }
        item(key = "stats_completion_pills", contentType = "stats_completion_pills") {
            StatsCompletionBreakdownRow(snapshot)
        }
        if (recentSessions.isNotEmpty()) {
            item(key = "stats_weekly_chart", contentType = "stats_weekly_chart") {
                WeeklyActivityChartCard(sessions = recentSessions)
            }
        }
        if (snapshot.systemPlaytime.isNotEmpty()) {
            item(key = "stats_playtime_header", contentType = "section_header") {
                Text(
                    text = stringResource(R.string.ui_playtime_by_system),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            val firstPlaytimeSlug = snapshot.systemPlaytime.firstOrNull()?.canonicalSlug
            items(snapshot.systemPlaytime, key = { it.canonicalSlug }, contentType = { "stat_row" }) { entry ->
                val isFirstFocusable = snapshot.nextAchievementTarget == null && entry.canonicalSlug == firstPlaytimeSlug
                Box(modifier = if (isFirstFocusable) topScrollMod else Modifier) {
                    SystemPlaytimeBarRow(
                        entry = entry,
                        maxSeconds = maxPlaytime,
                        focusRequester = if (isFirstFocusable) primaryFocus else null,
                        onClick = { onOpenSystem(entry.canonicalSlug) },
                    )
                }
            }
        }
        if (recentSessions.isNotEmpty()) {
            item(key = "stats_recent_sessions_header", contentType = "section_header") {
                Text(
                    text = stringResource(R.string.ui_recent_sessions),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(recentSessions.take(10), key = { it.id }, contentType = { "recent_session" }) { session ->
                RecentSessionRow(
                    entry =
                        RecentSessionEntry(
                            id = session.id,
                            gameId = session.gameId,
                            gameTitle = gameTitlesById[session.gameId] ?: session.gameId,
                            startedAtMs = session.startedAtMs,
                            activeSeconds = (session.activeDurationMs / 1000L).coerceAtLeast(0L),
                        ),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatsSummaryGrid(snapshot: StatsDashboardSnapshot) {
    val semanticColors = LocalOdinSemanticColors.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        val playtimeLabel = if (snapshot.totalPlaytimeSeconds > 0L) ParsingUtils.formatPlaytime(snapshot.totalPlaytimeSeconds) else "0m"
        StatsMetricCard(
            title = stringResource(R.string.ui_total_playtime),
            value = playtimeLabel,
            accent = MaterialTheme.colorScheme.primary,
        )
        StatsMetricCard(
            title = stringResource(R.string.ui_installed_library),
            value = "${snapshot.installedGames} / ${snapshot.totalGames}",
            accent = MaterialTheme.colorScheme.secondary,
        )
        StatsMetricCard(
            title = stringResource(R.string.ui_beaten_100),
            value = snapshot.completedGames.toString(),
            accent = semanticColors.statusCompleted,
        )
        StatsMetricCard(
            title = stringResource(R.string.settings_category_retroachievements),
            value = "${snapshot.totalRaEarned} / ${snapshot.totalRaPossible}",
            accent = semanticColors.trophyGold,
        )
    }
}

@Composable
private fun StatsMetricCard(
    title: String,
    value: String,
    accent: Color,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = accent)
            Text(text = title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NextAchievementChaseCard(
    target: NextAchievementTarget,
    focusRequester: FocusRequester,
    onOpenGame: () -> Unit,
) {
    val trophyGold = LocalOdinSemanticColors.current.trophyGold
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, trophyGold.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(shape = RoundedCornerShape(10.dp), modifier = Modifier.size(64.dp)) {
                AsyncImage(
                    model = target.game.effectiveCover,
                    contentDescription = target.game.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = trophyGold, modifier = Modifier.size(16.dp))
                    Text(
                        text = stringResource(R.string.ui_next_achievement_to_chase),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = trophyGold,
                    )
                }
                Text(
                    text = target.game.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.ui_remaining_complete, target.remaining, target.completionPercent),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ConsoleButton(onClick = onOpenGame, focusRequester = focusRequester) {
                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.ui_jump_in))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatsCompletionBreakdownRow(snapshot: StatsDashboardSnapshot) {
    val semanticColors = LocalOdinSemanticColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            BreakdownPill(label = "Playing: ${snapshot.playingCount}", color = semanticColors.statusPlaying)
            BreakdownPill(label = "Backlog: ${snapshot.backlogCount}", color = semanticColors.statusBacklog)
            BreakdownPill(label = "Completed: ${snapshot.completedGames}", color = semanticColors.statusCompleted)
        }
    }
}

@Composable
private fun BreakdownPill(
    label: String,
    color: Color,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.55f)),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun SystemPlaytimeBarRow(
    entry: SystemPlaytimeEntry,
    maxSeconds: Long,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val fraction = (entry.playtimeSeconds.toFloat() / maxSeconds.coerceAtLeast(1L).toFloat()).coerceIn(0.04f, 1f)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier =
            Modifier
                .fillMaxWidth()
                .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
                .consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = 12.dp,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ).consoleClickable(
                    cornerRadius = 12.dp,
                    interactionSource = interactionSource,
                    onClick = onClick,
                ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SystemIconBadge(slug = entry.canonicalSlug, customIconPath = null, size = 34.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(entry.platformName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = stringResource(R.string.ui_games_2, ParsingUtils.formatPlaytime(entry.playtimeSeconds), entry.gameCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Box(modifier = Modifier.fillMaxWidth()) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                    )
                }
            }
        }
    }
}
