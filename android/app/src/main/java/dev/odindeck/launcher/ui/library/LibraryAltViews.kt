package dev.odindeck.launcher.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.SquareGameTile
import dev.odindeck.launcher.ui.components.consoleFocusGradientBrush
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.scrollToTopOnFocus
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.theme.LocalOdinSemanticColors
import kotlinx.coroutines.launch

internal fun resolveTileAspectRatioFloat(tileAspectRatio: String): Float =
    when (tileAspectRatio) {
        LauncherPreferences.TILE_ASPECT_BOXART -> 2f / 3f
        LauncherPreferences.TILE_ASPECT_WIDE -> 16f / 9f
        else -> 1f
    }

@Composable
@Suppress("LongParameterList")
internal fun LibraryAltLayoutBody(
    libraryLayoutMode: String,
    screenKey: String,
    games: List<GameItem>,
    showFilterBar: Boolean,
    isActiveLayer: Boolean,
    filterCloseEpoch: Int,
    onOpenGame: (GameItem) -> Unit,
    onFocusGame: (GameItem) -> Unit,
    onOpenQuickActions: ((GameItem) -> Unit)?,
    headerContent: @Composable () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding),
    ) {
        headerContent()
        if (libraryLayoutMode == LauncherPreferences.LIBRARY_LAYOUT_LIST_DETAIL) {
            LibraryListDetailSplitView(
                screenKey = screenKey,
                games = games,
                showFilterBar = showFilterBar,
                isActiveLayer = isActiveLayer,
                extraRestoreEpoch = filterCloseEpoch,
                onOpenGame = onOpenGame,
                onFocusGame = onFocusGame,
                modifier = Modifier.weight(1f),
            )
        } else {
            LibraryCoverflowView(
                screenKey = screenKey,
                games = games,
                showFilterBar = showFilterBar,
                isActiveLayer = isActiveLayer,
                extraRestoreEpoch = filterCloseEpoch,
                onOpenGame = onOpenGame,
                onFocusGame = onFocusGame,
                onOpenQuickActions = onOpenQuickActions,
            )
        }
    }
}

@Composable
internal fun LibraryListDetailSplitView(
    screenKey: String,
    games: List<GameItem>,
    showFilterBar: Boolean,
    isActiveLayer: Boolean,
    extraRestoreEpoch: Int,
    onOpenGame: (GameItem) -> Unit,
    onFocusGame: (GameItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedGame by remember(games) { mutableStateOf(games.firstOrNull()) }
    val initialFocus = remember(screenKey) { FocusRequester() }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val firstRowScrollMod =
        Modifier.scrollToTopOnFocus(
            isScrolledPastTop = { shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) },
            onScrollToTop = { coroutineScope.launch { listState.animateScrollToItem(0) } },
        )
    RequestInitialFocus(
        focusRequester = initialFocus,
        key = "$screenKey:list_detail",
        enabled = games.isNotEmpty() && !showFilterBar && isActiveLayer,
        extraRestoreEpoch = extraRestoreEpoch,
    )

    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxSize().padding(bottom = 16.dp),
    ) {
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
            modifier = Modifier.weight(0.46f).fillMaxHeight(),
        ) {
            itemsIndexed(games, key = { _, g -> g.id }) { index, game ->
                ListDetailGameRow(
                    game = game,
                    selected = selectedGame?.id == game.id,
                    focusRequester = if (index == 0) initialFocus else null,
                    onFocused = {
                        selectedGame = game
                        onFocusGame(game)
                    },
                    onClick = { onOpenGame(game) },
                    modifier = if (index == 0) firstRowScrollMod else Modifier,
                )
            }
        }
        selectedGame?.let { preview ->
            ListDetailPreviewPane(
                game = preview,
                modifier = Modifier.weight(0.54f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun ListDetailGameRow(
    game: GameItem,
    selected: Boolean,
    focusRequester: FocusRequester?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val installedColor = LocalOdinSemanticColors.current.statusCompleted
    val mod = if (focusRequester != null) modifier.focusRequester(focusRequester) else modifier
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color =
            when {
                focused -> MaterialTheme.colorScheme.primaryContainer
                selected -> MaterialTheme.colorScheme.surfaceContainerHighest
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            },
        border =
            if (focused) {
                BorderStroke(2.5.dp, consoleFocusGradientBrush())
            } else {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            },
        modifier =
            mod.fillMaxWidth().onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = game.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = game.platformSlug.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (game.isInstalled) {
                Text(
                    text = "Installed",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = installedColor,
                )
            }
        }
    }
}

@Composable
private fun ListDetailPreviewPane(
    game: GameItem,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val artUrl = game.heroUrl?.takeIf { it.isNotBlank() } ?: game.coverUrl
            if (!artUrl.isNullOrBlank()) {
                AsyncImage(
                    model = artUrl,
                    contentDescription = game.title,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(14.dp)),
                )
            }
            Text(
                text = game.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${game.platformSlug.uppercase()} · ${if (game.isInstalled) "Installed" else "Cloud"}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            game.summary?.takeIf { it.isNotBlank() }?.let { desc ->
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun LibraryCoverflowView(
    screenKey: String,
    games: List<GameItem>,
    showFilterBar: Boolean,
    isActiveLayer: Boolean,
    extraRestoreEpoch: Int,
    onOpenGame: (GameItem) -> Unit,
    onFocusGame: (GameItem) -> Unit,
    onOpenQuickActions: ((GameItem) -> Unit)?,
) {
    var focusedGame by remember(games) { mutableStateOf(games.firstOrNull()) }
    val rowState = rememberLazyListState()
    val initialFocus = remember(screenKey) { FocusRequester() }
    RequestInitialFocus(
        focusRequester = initialFocus,
        key = "$screenKey:coverflow",
        enabled = games.isNotEmpty() && !showFilterBar && isActiveLayer,
        extraRestoreEpoch = extraRestoreEpoch,
    )

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LazyRow(
            state = rowState,
            contentPadding = ConsoleScreenChrome.RowContentPadding,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            itemsIndexed(games, key = { _, g -> g.id }) { index, game ->
                val isCenter = focusedGame?.id == game.id
                Box(
                    modifier =
                        Modifier.graphicsLayer {
                            val scale = if (isCenter) 1.08f else 0.90f
                            scaleX = scale
                            scaleY = scale
                            alpha = if (isCenter) 1f else 0.78f
                        },
                ) {
                    SquareGameTile(
                        game = game,
                        onClick = { onOpenGame(game) },
                        onFocused = {
                            focusedGame = game
                            onFocusGame(game)
                        },
                        onLongClick = onOpenQuickActions?.let { cb -> { cb(game) } },
                        focusRequester = if (index == 0) initialFocus else null,
                        titleMaxLines = 2,
                        modifier = Modifier.width(210.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        focusedGame?.let { current ->
            Text(
                text = current.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${current.platformSlug.uppercase()} · ${if (current.isInstalled) "Installed" else "Available in Cloud"}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
