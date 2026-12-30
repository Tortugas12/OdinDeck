@file:Suppress("MatchingDeclarationName")

package dev.odindeck.launcher.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.data.db.RetroAchievementEntity
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTextButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.theme.LocalOdinSemanticColors
import java.util.Locale

enum class RaAchievementFilter(
    val label: String,
) {
    ALL("All"),
    UNLOCKED("Unlocked"),
    LOCKED("Locked"),
}

fun buildRaBadgeUrl(
    badgeName: String,
    isEarned: Boolean,
): String? {
    val clean = badgeName.trim()
    if (clean.isEmpty()) return null
    val suffix = if (isEarned) "$clean.png" else "${clean}_lock.png"
    return "https://media.retroachievements.org/Badge/$suffix"
}

@Composable
fun GameDetailClearLogoHeader(
    clearLogoUrl: String?,
    title: String,
    modifier: Modifier = Modifier,
) {
    if (clearLogoUrl.isNullOrBlank()) return
    Box(
        modifier = modifier.fillMaxWidth().height(64.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        AsyncImage(
            model = clearLogoUrl,
            contentDescription = stringResource(R.string.ui_clear_logo, title),
            contentScale = ContentScale.Fit,
            modifier = Modifier.height(58.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameDetailRichMetadataRow(game: GameItem) {
    val semantics = LocalOdinSemanticColors.current
    val hasRichMeta =
        game.releaseYear != null ||
            !game.developer.isNullOrBlank() ||
            !game.publisher.isNullOrBlank() ||
            !game.genres.isNullOrBlank() ||
            game.rating != null
    if (!hasRichMeta) return

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        game.releaseYear?.let { year ->
            RichMetadataChip(label = year.toString())
        }
        game.developer?.takeIf { it.isNotBlank() }?.let { dev ->
            RichMetadataChip(label = dev)
        }
        game.publisher?.takeIf { it.isNotBlank() && !it.equals(game.developer, ignoreCase = true) }?.let { pub ->
            RichMetadataChip(label = pub)
        }
        game.genres?.takeIf { it.isNotBlank() }?.let { genres ->
            RichMetadataChip(label = genres)
        }
        game.rating?.takeIf { it > 0f }?.let { rating ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = semantics.trophyGold.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, semantics.trophyGold.copy(alpha = 0.45f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = semantics.trophyGold,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f / 5", rating),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = semantics.trophyGold,
                    )
                }
            }
        }
    }
}

@Composable
private fun RichMetadataChip(label: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun GameDetailScreenshotGallery(
    screenshotUrls: List<String>,
    videoPreviewUrl: String?,
) {
    if (screenshotUrls.isEmpty() && videoPreviewUrl.isNullOrBlank()) return
    var zoomedUrl by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MediaGalleryHeader(hasVideoPreview = !videoPreviewUrl.isNullOrBlank())
        if (screenshotUrls.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(screenshotUrls, key = { it }) { url ->
                    ScreenshotThumbCard(url = url, onClick = { zoomedUrl = url })
                }
            }
        }
    }
    zoomedUrl?.let { url -> ScreenshotZoomDialog(url = url, onDismiss = { zoomedUrl = null }) }
}

@Composable
private fun MediaGalleryHeader(hasVideoPreview: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = stringResource(R.string.ui_media_gallery), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (hasVideoPreview) {
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.ui_video_preview_available),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScreenshotThumbCard(
    url: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier =
            Modifier
                .width(220.dp)
                .aspectRatio(16f / 9f)
                .consoleClickable(cornerRadius = 12.dp, interactionSource = interaction, onClick = onClick),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier =
                Modifier
                    .fillMaxSize()
                    .consoleFocusRing(
                        isFocused = focused,
                        cornerRadius = 12.dp,
                        primaryColor = MaterialTheme.colorScheme.primary,
                        secondaryColor = MaterialTheme.colorScheme.secondary,
                    ),
        ) {
            AsyncImage(
                model = url,
                contentDescription = stringResource(R.string.ui_game_screenshot),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
            )
        }
    }
}

@Composable
private fun ScreenshotZoomDialog(
    url: String,
    onDismiss: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = { Text(stringResource(R.string.ui_screenshot_preview), fontWeight = FontWeight.Bold) },
        text = {
            AsyncImage(
                model = url,
                contentDescription = stringResource(R.string.ui_zoomed_screenshot),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)),
            )
        },
        confirmButton = {
            ConsoleTextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_close)) }
        },
    )
}

@Composable
fun RaAchievementsFilterHeader(
    earnedCount: Int,
    totalCount: Int,
    selectedFilter: RaAchievementFilter,
    onSelectFilter: (RaAchievementFilter) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.ui_retroachievements_2, earnedCount, totalCount),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RaAchievementFilter.entries.forEach { filter ->
                if (filter == selectedFilter) {
                    ConsoleButton(onClick = { onSelectFilter(filter) }) { Text(filter.label) }
                } else {
                    ConsoleOutlinedButton(onClick = { onSelectFilter(filter) }) { Text(filter.label) }
                }
            }
        }
    }
}

@Composable
fun RaAchievementBadgeRow(ach: RetroAchievementEntity) {
    val semantics = LocalOdinSemanticColors.current
    val badgeUrl = remember(ach.badgeName, ach.isEarned) { buildRaBadgeUrl(ach.badgeName, ach.isEarned) }
    val borderColor =
        when {
            ach.isEarnedHardcore -> semantics.trophyGold.copy(alpha = 0.7f)
            ach.isEarned -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else -> MaterialTheme.colorScheme.outlineVariant
        }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RaBadgeThumbnail(badgeUrl = badgeUrl, title = ach.title, isEarned = ach.isEarned)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = ach.title,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    RaModeChip(isEarned = ach.isEarned, isHardcore = ach.isEarnedHardcore)
                }
                Text(
                    text = ach.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                ach.earnedAt?.takeIf { it.isNotBlank() }?.let { timestamp ->
                    Text(
                        text = stringResource(R.string.ui_unlocked, timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = stringResource(R.string.ui_pts, ach.points),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (ach.isEarned) semantics.trophyGold else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RaBadgeThumbnail(
    badgeUrl: String?,
    title: String,
    isEarned: Boolean,
) {
    val semantics = LocalOdinSemanticColors.current
    Box(
        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (badgeUrl != null) {
            AsyncImage(
                model = badgeUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(if (isEarned) 1f else 0.45f),
            )
        } else {
            Icon(
                imageVector = if (isEarned) Icons.Rounded.Star else Icons.Rounded.Lock,
                contentDescription = null,
                tint = if (isEarned) semantics.trophyGold else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@Composable
private fun RaModeChip(
    isEarned: Boolean,
    isHardcore: Boolean,
) {
    val semantics = LocalOdinSemanticColors.current
    if (isHardcore) {
        Surface(shape = RoundedCornerShape(6.dp), color = semantics.trophyGold.copy(alpha = 0.2f)) {
            Text(
                text = stringResource(R.string.ui_hardcore),
                style = MaterialTheme.typography.labelSmall,
                color = semantics.trophyGold,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    } else if (isEarned) {
        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Text(
                text = stringResource(R.string.ui_softcore),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}
