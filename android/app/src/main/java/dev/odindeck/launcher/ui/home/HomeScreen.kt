package dev.odindeck.launcher.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.core.model.GameCollection
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SmartCollectionType
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.ui.HomeActions
import dev.odindeck.launcher.ui.HomeLibraryStats
import dev.odindeck.launcher.ui.apps.AppIconBadge
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.FavoriteHeartColor
import dev.odindeck.launcher.ui.components.LocalCouchModeActive
import dev.odindeck.launcher.ui.components.SquareGameTile
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.input.FocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.scrollToTopOnFocus
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.jellyfin.MediaPosterCard
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.systems.SystemIconBadge
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal const val COUCH_MODE_CAROUSEL_SCALE = 1.45f

@Composable
private fun QuickResumeStrip(
    lastArtemisHostLabel: String?,
    latestMediaItem: JellyfinMediaItem?,
    onWakePc: () -> Unit,
    onOpenMediaItem: (JellyfinMediaItem) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!lastArtemisHostLabel.isNullOrBlank()) {
            QuickResumeCard(
                icon = Icons.Rounded.Computer,
                label = "Artemis Host",
                title = lastArtemisHostLabel,
                onClick = onWakePc,
                modifier = Modifier.weight(1f),
            )
        }
        if (latestMediaItem != null) {
            val mediaTitle = latestMediaItem.seriesName?.takeIf { it.isNotBlank() }?.let { "$it · ${latestMediaItem.title}" }
                ?: latestMediaItem.title
            QuickResumeCard(
                icon = Icons.Rounded.LiveTv,
                label = "Continue Watching",
                title = mediaTitle,
                onClick = { onOpenMediaItem(latestMediaItem) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun QuickResumeCard(
    icon: ImageVector,
    label: String,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier =
            modifier
                .heightIn(min = 52.dp)
                .consoleFocusRing(focused = focused, shape = shape)
                .consoleClickable(interactionSource = interactionSource, shape = shape, onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = "Resume", modifier = Modifier.size(20.dp))
        }
    }
}

internal fun resolveHomeCarouselTileWidthDp(
    baseWidthDp: Int,
    couchModeActive: Boolean,
): Int = if (couchModeActive) (baseWidthDp * COUCH_MODE_CAROUSEL_SCALE).roundToInt() else baseWidthDp

private val HomeCarouselRowPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 12.dp)

private const val HOME_SCREEN_KEY = "tab:HOME"
private const val FOCUS_SPOTLIGHT_PRIMARY = "spotlight_primary"
private const val FOCUS_SPOTLIGHT_DETAILS = "spotlight_details"
internal const val FOCUS_SYNC_LIBRARIES = "sync_libraries"
internal const val FOCUS_OVERVIEW_STATS = "overview_stats"

@Composable
private fun rememberRestoredHomeListState(focusMemory: FocusMemoryStore): LazyListState {
    val saved = remember { focusMemory.get(HOME_SCREEN_KEY) }
    val listState =
        rememberLazyListState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    DisposableEffect(listState) {
        onDispose {
            focusMemory.recordScroll(
                HOME_SCREEN_KEY,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
            )
        }
    }
    return listState
}

@Composable
fun HomeScreen(
    recentGames: List<GameItem>,
    favoriteGames: List<GameItem>,
    installedApps: List<InstalledAppItem>,
    homeStats: HomeLibraryStats,
    isSyncing: Boolean,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    hasLoadedInitialLibrary: Boolean = true,
    collections: List<GameCollection> = emptyList(),
    favoritePlatforms: List<PlatformItem> = emptyList(),
    continueWatchingMedia: List<JellyfinMediaItem> = emptyList(),
    lastArtemisHostLabel: String? = null,
) {
    if (!hasLoadedInitialLibrary && recentGames.isEmpty() && favoriteGames.isEmpty() && continueWatchingMedia.isEmpty()) {
        Box(modifier = modifier.fillMaxSize())
        return
    }
    val visibleApps = remember(installedApps) { InstalledAppsRepository.filterApps(installedApps, null) }
    val pinnedApps = remember(visibleApps) { visibleApps.filter { it.isPinned } }
    val combinedStats = remember(homeStats, pinnedApps.size) { homeStats.copy(pinnedAppsCount = pinnedApps.size) }

    val focusMemory = LocalFocusMemoryStore.current
    val stageRestoreEpoch = LocalStageFocusRestoreEpoch.current
    var spotlightGameId by remember { mutableStateOf<String?>(null) }
    val activeSpotlight =
        remember(spotlightGameId, recentGames, favoriteGames) {
            resolveSpotlightGame(spotlightGameId, recentGames, favoriteGames)
        }
    LaunchedEffect(activeSpotlight?.id) {
        val spotlight = activeSpotlight ?: return@LaunchedEffect
        actions.onFocusGame(spotlight)
    }
    val savedFocusId = remember(stageRestoreEpoch) { focusMemory.lastFocusedId(HOME_SCREEN_KEY) }
    val hasSpotlight = activeSpotlight != null
    val restoredTargetId =
        remember(savedFocusId, hasSpotlight, favoriteGames, favoritePlatforms, pinnedApps, recentGames) {
            resolveHomeFocusTarget(savedFocusId, hasSpotlight, favoriteGames, favoritePlatforms, pinnedApps, recentGames)
        }
    val initialFocus = remember { FocusRequester() }
    RequestInitialFocus(
        focusRequester = initialFocus,
        key = Triple(HOME_SCREEN_KEY, hasSpotlight, hasLoadedInitialLibrary),
        enabled = restoredTargetId != null,
    )

    HomeScreenList(
        activeSpotlight = activeSpotlight,
        combinedStats = combinedStats,
        isSyncing = isSyncing,
        recentGames = recentGames,
        favoriteGames = favoriteGames,
        pinnedApps = pinnedApps,
        restoredTargetId = restoredTargetId,
        initialFocus = initialFocus,
        actions = actions,
        onFocusGame = { focusKey, game ->
            focusMemory.recordFocus(HOME_SCREEN_KEY, focusKey)
            spotlightGameId = game.id
            actions.onFocusGame(game)
        },
        modifier = modifier,
        collections = collections,
        favoritePlatforms = favoritePlatforms,
        continueWatchingMedia = continueWatchingMedia,
        lastArtemisHostLabel = lastArtemisHostLabel,
    )
}

@Composable
private fun HomeScreenList(
    activeSpotlight: GameItem?,
    combinedStats: HomeLibraryStats,
    isSyncing: Boolean,
    recentGames: List<GameItem>,
    favoriteGames: List<GameItem>,
    pinnedApps: List<InstalledAppItem>,
    restoredTargetId: String?,
    initialFocus: FocusRequester,
    actions: HomeActions,
    onFocusGame: (String, GameItem) -> Unit,
    modifier: Modifier = Modifier,
    collections: List<GameCollection> = emptyList(),
    favoritePlatforms: List<PlatformItem> = emptyList(),
    continueWatchingMedia: List<JellyfinMediaItem> = emptyList(),
    lastArtemisHostLabel: String? = null,
) {
    val focusMemory = LocalFocusMemoryStore.current
    val listState = rememberRestoredHomeListState(focusMemory)
    val coroutineScope = rememberCoroutineScope()

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = ConsoleScreenChrome.ScreenHorizontalPadding,
                end = ConsoleScreenChrome.ScreenHorizontalPadding,
                top = ConsoleScreenChrome.ScreenTopPadding,
                bottom = ConsoleScreenChrome.ScreenBottomClearance,
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val latestEpisode = continueWatchingMedia.firstOrNull()
        if (!lastArtemisHostLabel.isNullOrBlank() || latestEpisode != null) {
            item(key = "quick_resume_strip", contentType = "quick_resume_strip") {
                QuickResumeStrip(
                    lastArtemisHostLabel = lastArtemisHostLabel,
                    latestMediaItem = latestEpisode,
                    onWakePc = actions.onWakePc,
                    onOpenMediaItem = actions.onOpenMediaItem,
                )
            }
        }
        item(key = "hero_overview_row", contentType = "hero_overview") {
            Box(
                modifier =
                    Modifier.scrollToTopOnFocus(
                        isScrolledPastTop = {
                            shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
                        },
                        onScrollToTop = { coroutineScope.launch { listState.animateScrollToItem(0, 0) } },
                    ),
            ) {
                HomeHeroOverviewRow(
                    activeSpotlight = activeSpotlight,
                    combinedStats = combinedStats,
                    isSyncing = isSyncing,
                    restoredTargetId = restoredTargetId,
                    initialFocus = initialFocus,
                    actions = actions,
                    onRecordFocus = { id ->
                        focusMemory.recordFocus(HOME_SCREEN_KEY, id)
                        coroutineScope.launch { listState.animateScrollToItem(0, 0) }
                    },
                )
            }
        }
        item(key = "favorites_section", contentType = "favorites_section") {
            FavoritesHubSection(
                favoriteGames = favoriteGames,
                favoritePlatforms = favoritePlatforms,
                pinnedApps = pinnedApps,
                restoredFocusId = restoredTargetId,
                initialFocusRequester = initialFocus,
                actions = actions,
                onFocusGame = { g -> onFocusGame("fav:${g.id}", g) },
                onFocusPlatform = { p -> focusMemory.recordFocus(HOME_SCREEN_KEY, "fav_sys:${p.id}") },
                onFocusApp = { app -> focusMemory.recordFocus(HOME_SCREEN_KEY, "app:${app.packageName}") },
            )
        }
        if (recentGames.size > 1) {
            item(key = "continue_playing", contentType = "continue_playing") {
                ContinuePlayingSection(
                    recentGames = recentGames,
                    restoredFocusId = restoredTargetId,
                    initialFocus = initialFocus,
                    onOpenGame = actions.onQuickResumeGame,
                    onOpenQuickActions = actions.onOpenGame,
                    onFocusGame = { game -> onFocusGame("recent:${game.id}", game) },
                )
            }
        }
        if (continueWatchingMedia.isNotEmpty()) {
            item(key = "continue_watching_media", contentType = "continue_watching_media") {
                ContinueWatchingMediaSection(
                    items = continueWatchingMedia,
                    onOpenMediaItem = actions.onOpenMediaItem,
                    onOpenMediaDetails = actions.onOpenMediaDetails,
                    onFocusMediaItem = actions.onFocusMediaItem,
                )
            }
        }
        item(key = "collections_shelf", contentType = "collections_shelf") {
            HomeCollectionsShelf(
                collections = collections,
                onSelectCollection = actions.onSelectCollection,
                onChipFocused = {
                    coroutineScope.launch {
                        listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0), 200)
                    }
                },
            )
        }
    }
}

private fun resolveSpotlightGame(
    spotlightGameId: String?,
    recentGames: List<GameItem>,
    favoriteGames: List<GameItem>,
): GameItem? =
    spotlightGameId?.let { id ->
        recentGames.firstOrNull { it.id == id } ?: favoriteGames.firstOrNull { it.id == id }
    } ?: recentGames.firstOrNull()

@Composable
private fun HomeHeroOverviewRow(
    activeSpotlight: GameItem?,
    combinedStats: HomeLibraryStats,
    isSyncing: Boolean,
    restoredTargetId: String?,
    initialFocus: FocusRequester,
    actions: HomeActions,
    onRecordFocus: (String) -> Unit,
) {
    val isCompactPortrait = rememberIsCompactPortrait()
    if (activeSpotlight != null) {
        val spotlightBanner: @Composable (Modifier) -> Unit = { bannerModifier ->
            SpotlightQuickResumeBanner(
                game = activeSpotlight,
                primaryFocusRequester = if (restoredTargetId == FOCUS_SPOTLIGHT_PRIMARY) initialFocus else null,
                detailsFocusRequester = if (restoredTargetId == FOCUS_SPOTLIGHT_DETAILS) initialFocus else null,
                onQuickResume = { actions.onQuickResumeGame(activeSpotlight) },
                onOpenDetails = { actions.onOpenGame(activeSpotlight) },
                onPrimaryFocused = {
                    onRecordFocus(FOCUS_SPOTLIGHT_PRIMARY)
                    actions.onFocusGame(activeSpotlight)
                    actions.onFocusHero(activeSpotlight.effectiveHero ?: activeSpotlight.effectiveCover)
                },
                onDetailsFocused = {
                    onRecordFocus(FOCUS_SPOTLIGHT_DETAILS)
                    actions.onFocusGame(activeSpotlight)
                    actions.onFocusHero(activeSpotlight.effectiveHero ?: activeSpotlight.effectiveCover)
                },
                modifier = bannerModifier,
            )
        }
        val overviewPanel: @Composable (Modifier) -> Unit = { panelModifier ->
            CompactLibraryOverviewPanel(
                stats = combinedStats,
                isSyncing = isSyncing,
                onSyncNow = actions.onSyncNow,
                onOpenStats = actions.onOpenStats,
                statsFocusRequester = if (restoredTargetId == FOCUS_OVERVIEW_STATS) initialFocus else null,
                onStatsFocused = { onRecordFocus(FOCUS_OVERVIEW_STATS) },
                syncFocusRequester = if (restoredTargetId == FOCUS_SYNC_LIBRARIES) initialFocus else null,
                onSyncFocused = { onRecordFocus(FOCUS_SYNC_LIBRARIES) },
                modifier = panelModifier,
            )
        }
        if (isCompactPortrait) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                spotlightBanner(Modifier.fillMaxWidth().heightIn(min = 162.dp))
                overviewPanel(Modifier.fillMaxWidth().heightIn(min = 156.dp))
            }
        } else {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
                        .heightIn(min = 162.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                spotlightBanner(Modifier.weight(0.56f).fillMaxHeight())
                overviewPanel(Modifier.weight(0.44f).fillMaxHeight())
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.SportsEsports,
                title = "Connect RomM, Local ROMs, or PC Streaming",
                message =
                    "Pick your Base ROM Folder via Android SAF or pair RomM / Playnite in Settings " +
                        "to build your console library.",
                primaryActionLabel = "Setup",
                onPrimaryAction = actions.onOpenSettings,
                scrollable = false,
                fillViewport = false,
            )
            ConsoleStatsBar(
                stats = combinedStats,
                isSyncing = isSyncing,
                onSyncNow = actions.onSyncNow,
                onOpenStats = actions.onOpenStats,
                statsFocusRequester = if (restoredTargetId == FOCUS_OVERVIEW_STATS) initialFocus else null,
                onStatsFocused = { onRecordFocus(FOCUS_OVERVIEW_STATS) },
                syncFocusRequester = if (restoredTargetId == FOCUS_SYNC_LIBRARIES) initialFocus else null,
                onSyncFocused = { onRecordFocus(FOCUS_SYNC_LIBRARIES) },
            )
        }
    }
}

@Composable
private fun ContinuePlayingSection(
    recentGames: List<GameItem>,
    restoredFocusId: String?,
    initialFocus: FocusRequester,
    onOpenGame: (GameItem) -> Unit,
    onOpenQuickActions: (GameItem) -> Unit,
    onFocusGame: (GameItem) -> Unit,
) {
    val couchModeActive = LocalCouchModeActive.current
    Column {
        SectionTitle("Continue Playing")
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = HomeCarouselRowPadding,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(recentGames, key = { it.id }, contentType = { "game_tile" }) { game ->
                SquareGameTile(
                    game = game,
                    onClick = { onOpenGame(game) },
                    onLongClick = { onOpenQuickActions(game) },
                    onFocused = { onFocusGame(game) },
                    focusRequester = if (restoredFocusId == "recent:${game.id}") initialFocus else null,
                    modifier = Modifier.width(resolveHomeCarouselTileWidthDp(138, couchModeActive).dp),
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingMediaSection(
    items: List<JellyfinMediaItem>,
    onOpenMediaItem: (JellyfinMediaItem) -> Unit,
    onOpenMediaDetails: (JellyfinMediaItem) -> Unit,
    onFocusMediaItem: (JellyfinMediaItem?) -> Unit,
) {
    val couchModeActive = LocalCouchModeActive.current
    Column {
        SectionTitle("Continue Watching")
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = HomeCarouselRowPadding,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { "media:${it.id}" }, contentType = { "media_poster" }) { item ->
                MediaPosterCard(
                    item = item,
                    onClick = { onOpenMediaItem(item) },
                    onLongClick = { onOpenMediaDetails(item) },
                    onFocused = { onFocusMediaItem(item) },
                    modifier = Modifier.width(resolveHomeCarouselTileWidthDp(132, couchModeActive).dp),
                )
            }
        }
    }
}

internal fun resolveHomeFocusTarget(
    savedId: String?,
    hasSpotlight: Boolean,
    favoriteGames: List<GameItem>,
    favoritePlatforms: List<PlatformItem>,
    pinnedApps: List<InstalledAppItem>,
    recentGames: List<GameItem>,
): String? {
    val validIds =
        buildSet {
            if (hasSpotlight) {
                add(FOCUS_SPOTLIGHT_PRIMARY)
                add(FOCUS_SPOTLIGHT_DETAILS)
            }
            add(FOCUS_SYNC_LIBRARIES)
            add(FOCUS_OVERVIEW_STATS)
            favoriteGames.forEach { add("fav:${it.id}") }
            favoritePlatforms.forEach { add("fav_sys:${it.id}") }
            pinnedApps.forEach { add("app:${it.packageName}") }
            if (recentGames.size > 1) {
                recentGames.forEach { add("recent:${it.id}") }
            }
        }
    if (savedId != null && savedId in validIds) return savedId
    return if (hasSpotlight) FOCUS_SPOTLIGHT_PRIMARY else FOCUS_SYNC_LIBRARIES
}

@Composable
private fun CompactLibraryOverviewPanel(
    stats: HomeLibraryStats,
    isSyncing: Boolean,
    onSyncNow: () -> Unit,
    onOpenStats: () -> Unit,
    statsFocusRequester: FocusRequester?,
    onStatsFocused: () -> Unit,
    syncFocusRequester: FocusRequester?,
    onSyncFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playtimeText =
        if (stats.totalPlaytimeSeconds > 0L) {
            ParsingUtils.formatPlaytime(stats.totalPlaytimeSeconds)
        } else {
            "0m"
        }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SectionTitle("Library Overview")
            OverviewHeaderActions(
                isSyncing = isSyncing,
                compactSyncLabel = true,
                onOpenStats = onOpenStats,
                onSyncNow = onSyncNow,
                statsFocusRequester = statsFocusRequester,
                onStatsFocused = onStatsFocused,
                syncFocusRequester = syncFocusRequester,
                onSyncFocused = onSyncFocused,
            )
        }
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatTile(
                label = "Total Playtime",
                value = playtimeText,
                icon = Icons.Rounded.Schedule,
                accent = MaterialTheme.colorScheme.primary,
                compact = true,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            StatTile(
                label = "Installed",
                value = stats.installedCount.toString(),
                icon = Icons.Rounded.DownloadDone,
                accent = MaterialTheme.colorScheme.secondary,
                compact = true,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatTile(
                label = "Total Library",
                value = stats.totalGamesCount.toString(),
                icon = Icons.Rounded.SportsEsports,
                accent = MaterialTheme.colorScheme.tertiary,
                compact = true,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            StatTile(
                label = "Favorites",
                value = stats.totalFavoritesCount.toString(),
                icon = Icons.Rounded.Favorite,
                accent = FavoriteHeartColor,
                compact = true,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun ConsoleStatsBar(
    stats: HomeLibraryStats,
    isSyncing: Boolean,
    onSyncNow: () -> Unit,
    onOpenStats: () -> Unit,
    statsFocusRequester: FocusRequester?,
    onStatsFocused: () -> Unit,
    syncFocusRequester: FocusRequester?,
    onSyncFocused: () -> Unit,
) {
    val isCompactPortrait = rememberIsCompactPortrait()
    val playtimeText =
        if (stats.totalPlaytimeSeconds > 0L) {
            ParsingUtils.formatPlaytime(stats.totalPlaytimeSeconds)
        } else {
            "0m"
        }
    Column(verticalArrangement = Arrangement.spacedBy(if (isCompactPortrait) 8.dp else 10.dp)) {
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SectionTitle("Library Overview")
            OverviewHeaderActions(
                isSyncing = isSyncing,
                compactSyncLabel = isCompactPortrait,
                onOpenStats = onOpenStats,
                onSyncNow = onSyncNow,
                statsFocusRequester = statsFocusRequester,
                onStatsFocused = onStatsFocused,
                syncFocusRequester = syncFocusRequester,
                onSyncFocused = onSyncFocused,
            )
        }
        if (isCompactPortrait) {
            CompactStatsTwoByTwoGrid(stats = stats, playtimeText = playtimeText)
        } else {
            LandscapeStatsFourColumnRow(stats = stats, playtimeText = playtimeText)
        }
    }
}

@Composable
private fun CompactStatsTwoByTwoGrid(
    stats: HomeLibraryStats,
    playtimeText: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatTile(
            label = "Total Playtime",
            value = playtimeText,
            icon = Icons.Rounded.Schedule,
            accent = MaterialTheme.colorScheme.primary,
            compact = true,
            modifier = Modifier.weight(1f),
        )
        StatTile(
            label = "Installed",
            value = stats.installedCount.toString(),
            icon = Icons.Rounded.DownloadDone,
            accent = MaterialTheme.colorScheme.secondary,
            compact = true,
            modifier = Modifier.weight(1f),
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatTile(
            label = "Total Library",
            value = stats.totalGamesCount.toString(),
            icon = Icons.Rounded.SportsEsports,
            accent = MaterialTheme.colorScheme.tertiary,
            compact = true,
            modifier = Modifier.weight(1f),
        )
        StatTile(
            label = "Favorites",
            value = stats.totalFavoritesCount.toString(),
            icon = Icons.Rounded.Favorite,
            accent = FavoriteHeartColor,
            compact = true,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun LandscapeStatsFourColumnRow(
    stats: HomeLibraryStats,
    playtimeText: String,
) {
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
            accent = FavoriteHeartColor,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(if (compact) 14.dp else 16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Row(
            modifier =
                Modifier.padding(
                    horizontal = if (compact) 10.dp else 14.dp,
                    vertical = if (compact) 6.dp else 12.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(if (compact) 18.dp else 22.dp),
            )
            Column {
                Text(
                    text = value,
                    style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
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
    favoritePlatforms: List<PlatformItem>,
    pinnedApps: List<InstalledAppItem>,
    restoredFocusId: String?,
    initialFocusRequester: FocusRequester,
    actions: HomeActions,
    onFocusGame: (GameItem) -> Unit,
    onFocusPlatform: (PlatformItem) -> Unit,
    onFocusApp: (InstalledAppItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Favorites")
        if (favoriteGames.isEmpty() && favoritePlatforms.isEmpty() && pinnedApps.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Favorite any game or system (X → Details → Favorite) or pin any app in Apps to keep it here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                )
            }
        } else {
            if (favoriteGames.isNotEmpty()) {
                val couchModeActive = LocalCouchModeActive.current
                LazyRow(
                    contentPadding = HomeCarouselRowPadding,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(favoriteGames, key = { it.id }, contentType = { "game_tile" }) { game ->
                        SquareGameTile(
                            game = game,
                            onClick = { actions.onQuickResumeGame(game) },
                            onLongClick = { actions.onOpenGame(game) },
                            onFocused = { onFocusGame(game) },
                            focusRequester = if (restoredFocusId == "fav:${game.id}") initialFocusRequester else null,
                            modifier = Modifier.width(resolveHomeCarouselTileWidthDp(142, couchModeActive).dp),
                        )
                    }
                }
            }
            if (favoritePlatforms.isNotEmpty()) {
                LazyRow(
                    contentPadding = ConsoleScreenChrome.RowContentPadding,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(favoritePlatforms, key = { it.id }, contentType = { "system_chip" }) { platform ->
                        FavoriteSystemChip(
                            platform = platform,
                            onClick = { actions.onOpenPlatform(platform) },
                            onFocused = { onFocusPlatform(platform) },
                            focusRequester = if (restoredFocusId == "fav_sys:${platform.id}") initialFocusRequester else null,
                        )
                    }
                }
            }
            if (pinnedApps.isNotEmpty()) {
                LazyRow(
                    contentPadding = ConsoleScreenChrome.RowContentPadding,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(pinnedApps, key = { it.packageName }, contentType = { "pinned_app_chip" }) { app ->
                        PinnedAppChip(
                            app = app,
                            onClick = { actions.onLaunchApp(app.packageName) },
                            onFocused = { onFocusApp(app) },
                            focusRequester = if (restoredFocusId == "app:${app.packageName}") initialFocusRequester else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteSystemChip(
    platform: PlatformItem,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    focusRequester: FocusRequester?,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) onFocused()
    }
    Box(
        modifier =
            Modifier.consoleClickable(
                interactionSource = interactionSource,
                onClick = onClick,
                focusRequester = focusRequester,
            ),
    ) {
        Surface(
            shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier =
                Modifier.consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = ConsoleScreenChrome.CardCornerRadius,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SystemIconBadge(
                    slug = platform.fsSlug.ifBlank { platform.slug },
                    customIconPath = platform.customIconPath,
                    size = 26.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text(platform.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = FavoriteHeartColor,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun SpotlightQuickResumeBanner(
    game: GameItem,
    primaryFocusRequester: FocusRequester?,
    detailsFocusRequester: FocusRequester?,
    onQuickResume: () -> Unit,
    onOpenDetails: () -> Unit,
    onPrimaryFocused: () -> Unit,
    onDetailsFocused: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth().height(178.dp),
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 10.dp,
        modifier = modifier,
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
                modifier = Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                SpotlightMetadataHeader(game = game)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ConsoleButton(
                        onClick = onQuickResume,
                        focusRequester = primaryFocusRequester,
                        onFocused = onPrimaryFocused,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (game.isInstalled) "Quick Resume" else "Download", maxLines = 1)
                    }
                    ConsoleTonalButton(
                        onClick = onOpenDetails,
                        focusRequester = detailsFocusRequester,
                        onFocused = onDetailsFocused,
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Details", maxLines = 1)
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
            style = MaterialTheme.typography.titleLarge,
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
    onFocused: () -> Unit,
    focusRequester: FocusRequester?,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) onFocused()
    }
    Box(
        modifier =
            Modifier.consoleClickable(
                interactionSource = interactionSource,
                onClick = onClick,
                focusRequester = focusRequester,
            ),
    ) {
        Surface(
            shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier =
                Modifier.consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = ConsoleScreenChrome.CardCornerRadius,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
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
}

@Composable
private fun OverviewHeaderActions(
    isSyncing: Boolean,
    compactSyncLabel: Boolean,
    onOpenStats: () -> Unit,
    onSyncNow: () -> Unit,
    statsFocusRequester: FocusRequester?,
    onStatsFocused: () -> Unit,
    syncFocusRequester: FocusRequester?,
    onSyncFocused: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ConsoleOutlinedButton(
            onClick = onOpenStats,
            focusRequester = statsFocusRequester,
            onFocused = onStatsFocused,
        ) {
            Icon(Icons.Rounded.BarChart, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Stats", maxLines = 1, softWrap = false)
        }
        ConsoleTonalButton(
            onClick = onSyncNow,
            focusRequester = syncFocusRequester,
            onFocused = onSyncFocused,
        ) {
            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text =
                    when {
                        isSyncing -> "Syncing..."
                        compactSyncLabel -> "Sync"
                        else -> "Sync Libraries"
                    },
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun HomeCollectionsShelf(
    collections: List<GameCollection>,
    onSelectCollection: (String?) -> Unit,
    onChipFocused: () -> Unit = {},
) {
    Column(
        modifier = Modifier.padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionTitle("Collections")
        LazyRow(
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(SmartCollectionType.entries, key = { it.id }, contentType = { "smart_collection_chip" }) { smart ->
                ConsoleFilterChip(
                    selected = false,
                    onClick = { onSelectCollection(smart.id) },
                    onFocused = onChipFocused,
                    label = { Text(smart.label) },
                )
            }
            items(collections, key = { it.id }, contentType = { "collection_chip" }) { col ->
                ConsoleFilterChip(
                    selected = false,
                    onClick = { onSelectCollection(col.id) },
                    onFocused = onChipFocused,
                    label = { Text("${col.name} (${col.gameIds.size})") },
                )
            }
        }
    }
}
