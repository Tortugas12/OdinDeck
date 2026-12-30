package dev.odindeck.launcher.ui.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.data.db.PlaySessionEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

@Immutable
data class DailyActivityBucket(
    val dayLabel: String,
    val totalSeconds: Long,
)

@Immutable
data class RecentSessionEntry(
    val id: String,
    val gameId: String,
    val gameTitle: String,
    val startedAtMs: Long,
    val activeSeconds: Long,
)

fun aggregateDailyActivity(
    sessions: List<PlaySessionEntity>,
    nowMs: Long = System.currentTimeMillis(),
    days: Int = 7,
    zoneId: ZoneId = ZoneId.systemDefault(),
): List<DailyActivityBucket> {
    val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
    val startDate = today.minusDays((days - 1).coerceAtLeast(0).toLong())
    val totalsByDate = mutableMapOf<LocalDate, Long>()
    for (session in sessions) {
        val date = Instant.ofEpochMilli(session.startedAtMs).atZone(zoneId).toLocalDate()
        if (!date.isBefore(startDate) && !date.isAfter(today)) {
            val sec = (session.activeDurationMs / 1000L).coerceAtLeast(0L)
            totalsByDate[date] = (totalsByDate[date] ?: 0L) + sec
        }
    }
    return (0 until days).map { offset ->
        val date = startDate.plusDays(offset.toLong())
        val label = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
        DailyActivityBucket(
            dayLabel = label,
            totalSeconds = totalsByDate[date] ?: 0L,
        )
    }
}

@Composable
fun WeeklyActivityChartCard(
    sessions: List<PlaySessionEntity>,
    modifier: Modifier = Modifier,
) {
    val buckets = remember(sessions) { aggregateDailyActivity(sessions) }
    val totalWeekSeconds = remember(buckets) { buckets.sumOf { it.totalSeconds } }
    val maxSeconds = remember(buckets) { buckets.maxOfOrNull { it.totalSeconds }?.coerceAtLeast(60L) ?: 60L }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.ui_7_day_activity),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text =
                        if (totalWeekSeconds > 0L) {
                            "${ParsingUtils.formatPlaytime(totalWeekSeconds)} this week"
                        } else {
                            "No sessions this week"
                        },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(92.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                buckets.forEach { bucket ->
                    val fraction = (bucket.totalSeconds.toFloat() / maxSeconds.toFloat()).coerceIn(0.06f, 1f)
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth(0.65f)
                                    .height((64f * fraction).dp)
                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                    .background(
                                        if (bucket.totalSeconds > 0L) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        },
                                    ),
                        )
                        Text(
                            text = bucket.dayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RecentSessionRow(
    entry: RecentSessionEntry,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = entry.gameTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = ParsingUtils.formatRelativeTime(entry.startedAtMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = ParsingUtils.formatPlaytime(entry.activeSeconds),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
