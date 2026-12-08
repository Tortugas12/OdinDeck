package dev.odindeck.launcher.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.ui.QuickActionsCallbacks
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons

@Composable
fun QuickActionsModal(
    game: GameItem,
    callbacks: QuickActionsCallbacks,
    is3dSbsCapable: Boolean = false,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val primaryFocus = rememberDialogInitialFocusRequester(game.id)
    ConsoleAlertDialog(
        onDismissRequest = callbacks.onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier =
            Modifier
                .fillMaxWidth(0.62f)
                .widthIn(min = 420.dp, max = 520.dp)
                .consoleDialogKeys(swapNintendo, callbacks.onDismiss),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        title = { QuickActionsHeader(game) },
        text = {
            QuickActionsBody(
                game = game,
                callbacks = callbacks,
                primaryFocusRequester = primaryFocus,
                is3dSbsCapable = is3dSbsCapable,
            )
        },
        confirmButton = { ConsoleTextButton(onClick = callbacks.onDismiss) { Text("Close") } },
    )
}

@Composable
private fun QuickActionsHeader(game: GameItem) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = RoundedCornerShape(10.dp), modifier = Modifier.size(48.dp)) {
            AsyncImage(
                model = game.effectiveCover,
                contentDescription = game.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(game.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta =
                buildList {
                    if (game.playtimeSeconds > 0L) add(ParsingUtils.formatPlaytime(game.playtimeSeconds))
                    game.lastPlayedAt?.takeIf { it > 0L }?.let { add(ParsingUtils.formatRelativeTime(it)) }
                    add(if (game.isInstalled) "Installed" else "Not Installed")
                }.joinToString(" • ")
            Text(meta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun QuickActionsBody(
    game: GameItem,
    callbacks: QuickActionsCallbacks,
    primaryFocusRequester: FocusRequester,
    is3dSbsCapable: Boolean,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
    ) {
        ConsoleButton(
            onClick = {
                callbacks.onDismiss()
                callbacks.onLaunchOrDownload(game)
            },
            focusRequester = primaryFocusRequester,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(if (game.isInstalled) Icons.Rounded.PlayArrow else Icons.Rounded.CloudDownload, null)
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (game.isInstalled) "Quick Resume / Launch" else "Download / Install",
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (game.isInstalled && callbacks.onLaunchIn3dSbs != null) {
            ConsoleTonalButton(
                onClick = {
                    callbacks.onDismiss()
                    callbacks.onLaunchIn3dSbs.invoke(game)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.ViewInAr, null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Launch in 3D SBS (3840×1080)",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        ConsoleTonalButton(
            onClick = {
                callbacks.onDismiss()
                callbacks.onOpenDetails(game)
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Info, null)
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Game Details & Artwork",
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (game.isInstalled && game.sourceType == SourceType.ROMM) {
            ConsoleTonalButton(
                onClick = {
                    callbacks.onDismiss()
                    callbacks.onSyncSavesNow(game)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Sync, null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Sync Saves Now",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        QuickActionsSecondaryButtons(game = game, callbacks = callbacks)
        ConsoleToggleRow(
            label = "3D SBS Capable",
            checked = is3dSbsCapable,
            onCheckedChange = { callbacks.onToggle3dSbsCapable(game) },
        )
    }
}

@Composable
private fun QuickActionsSecondaryButtons(
    game: GameItem,
    callbacks: QuickActionsCallbacks,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        ConsoleTonalButton(
            onClick = {
                callbacks.onCycleCompletionStatus(game)
                callbacks.onDismiss()
            },
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.Flag, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Status: ${game.completionStatus.next().label}",
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ConsoleTonalButton(
            onClick = {
                callbacks.onDismiss()
                callbacks.onOpenCollections(game)
            },
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.Bookmarks, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Collections",
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    QuickActionsFlagRow(game = game, callbacks = callbacks)
    if (game.isInstalled && game.sourceType == SourceType.ROMM) {
        ConsoleOutlinedButton(
            onClick = {
                callbacks.onDeleteLocalRom(game)
                callbacks.onDismiss()
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Delete Local ROM",
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QuickActionsFlagRow(
    game: GameItem,
    callbacks: QuickActionsCallbacks,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        ConsoleOutlinedButton(
            onClick = {
                callbacks.onToggleFavorite(game)
                callbacks.onDismiss()
            },
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = null,
                tint = if (game.isFavorite) FavoriteHeartColor else LocalContentColor.current,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (game.isFavorite) "Favorited" else "Favorite",
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ConsoleOutlinedButton(
            onClick = {
                callbacks.onToggleHidden(game)
                callbacks.onDismiss()
            },
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.VisibilityOff, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (game.isHidden) "Unhide" else "Hide",
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
