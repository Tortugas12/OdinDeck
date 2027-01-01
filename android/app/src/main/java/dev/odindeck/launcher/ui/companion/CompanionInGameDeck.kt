package dev.odindeck.launcher.ui.companion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.core.display.CompanionCommand
import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.PcHotkey
import dev.odindeck.launcher.core.media.CompanionMediaController
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.db.RetroAchievementEntity
import dev.odindeck.launcher.data.telemetry.DeviceTelemetrySnapshot
import dev.odindeck.launcher.data.telemetry.RetroArchCommand
import dev.odindeck.launcher.data.telemetry.RetroArchPlayState
import dev.odindeck.launcher.data.telemetry.RetroArchStatus
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.XrBeastControlsList
import dev.odindeck.plugin.XrDisplayAspectMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

internal fun cardLabelsFor(hasXrBeast: Boolean): List<String> =
    if (hasXrBeast) {
        listOf("VITURE Beast", "Artwork", "Media", "Telemetry", "RA", "Controls")
    } else {
        listOf("Artwork", "Media", "Telemetry", "RA", "Controls")
    }

@Composable
fun CompanionInGameDeck(
    state: CompanionDisplayState,
    telemetry: DeviceTelemetrySnapshot,
    retroArchStatus: RetroArchStatus,
    achievements: List<RetroAchievementEntity>,
    onPageChanged: (Int) -> Unit,
    onCommand: (CompanionCommand) -> Unit,
    modifier: Modifier = Modifier,
    onOpenAppDrawer: () -> Unit = {},
    mediaSnapshot: MediaSessionSnapshot = MediaSessionSnapshot(),
    mediaController: CompanionMediaController? = null,
    installedApps: List<InstalledAppItem> = emptyList(),
) {
    val hasXrBeast = state.xrState?.isConnected == true
    val labels = remember(hasXrBeast) { cardLabelsFor(hasXrBeast) }
    val initialPage = if (hasXrBeast) 0 else state.activeCardIndex.coerceIn(0, labels.lastIndex)
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { labels.size })
    val pagerScope = rememberCoroutineScope()
    LaunchedEffect(hasXrBeast) {
        if (hasXrBeast) {
            pagerState.scrollToPage(0)
        } else if (pagerState.currentPage >= labels.size) {
            pagerState.scrollToPage(0)
        }
    }
    LaunchedEffect(pagerState.currentPage) {
        onPageChanged(pagerState.currentPage)
    }

    Surface(
        color = Color.Black,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxSize(),
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            InGameDeckTopBar(
                labels = labels,
                activePage = pagerState.currentPage,
                isDimmed = state.isDimmed,
                onSelectPage = { page -> pagerScope.launch { pagerState.animateScrollToPage(page) } },
                onOpenAppDrawer = onOpenAppDrawer,
                onCommand = onCommand,
            )
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { page ->
                InGameDeckPageContent(
                    logicalPage = if (hasXrBeast) page - 1 else page,
                    state = state,
                    telemetry = telemetry,
                    retroArchStatus = retroArchStatus,
                    achievements = achievements,
                    mediaSnapshot = mediaSnapshot,
                    mediaController = mediaController,
                    installedApps = installedApps,
                    onCommand = onCommand,
                )
            }
            val mediaPageIndex = if (hasXrBeast) 2 else 1
            if (
                shouldShowCompanionMiniPlayer(
                    mode = state.mode,
                    hasActiveSession = mediaSnapshot.activeSession != null,
                    isOnMediaTab = pagerState.currentPage == mediaPageIndex,
                )
            ) {
                CompanionMiniPlayerStrip(
                    snapshot = mediaSnapshot,
                    mediaController = mediaController,
                    onOpenFullMedia = { pagerScope.launch { pagerState.animateScrollToPage(mediaPageIndex) } },
                )
            }
        }
    }
}

@Composable
private fun InGameDeckPageContent(
    logicalPage: Int,
    state: CompanionDisplayState,
    telemetry: DeviceTelemetrySnapshot,
    retroArchStatus: RetroArchStatus,
    achievements: List<RetroAchievementEntity>,
    mediaSnapshot: MediaSessionSnapshot,
    mediaController: CompanionMediaController?,
    installedApps: List<InstalledAppItem>,
    onCommand: (CompanionCommand) -> Unit,
) {
    when (logicalPage) {
        -1 -> VitureBeastInGameCard(state = state, onCommand = onCommand)
        0 ->
            OledMutedArtCard(
                game = state.activeGame,
                oledShiftEnabled = state.oledShiftEnabled,
                telemetry = telemetry,
                retroArchStatus = retroArchStatus,
            )
        1 ->
            CompanionMediaTab(
                snapshot = mediaSnapshot,
                mediaController = mediaController,
                installedApps = installedApps,
            )
        2 ->
            TelemetryDashboardCard(
                telemetry = telemetry,
                retroArchStatus = retroArchStatus,
                retroArchPort = state.retroArchPort,
            )
        3 ->
            UnearnedRaChecklistCard(
                game = state.activeGame,
                achievements = achievements,
                onCommand = onCommand,
            )
        else ->
            QuickControlsCard(
                state = state,
                retroArchStatus = retroArchStatus,
                onCommand = onCommand,
            )
    }
}

@Composable
internal fun VitureBeastInGameCard(
    state: CompanionDisplayState,
    onCommand: (CompanionCommand) -> Unit,
) {
    val xrState = state.xrState ?: return
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "viture_beast_header") {
                Text(
                    text = xrState.deviceName.ifBlank { "VITURE Beast" } + " Controls",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            item(key = "viture_beast_controls") {
                XrBeastControlsList(
                    state = xrState,
                    ultraWideEnabled = xrState.aspectMode == XrDisplayAspectMode.ULTRAWIDE_32_9,
                    glanceDownEnabled = state.xrGlanceDownEnabled,
                    onCommand = { cmd -> onCommand(CompanionCommand.SendXrCommand(cmd)) },
                    onToggleUltraWide = { enabled -> onCommand(CompanionCommand.SetXrUltraWide(enabled)) },
                    onToggleGlanceDown = { enabled -> onCommand(CompanionCommand.SetXrGlanceDown(enabled)) },
                    sbsDepthStep = state.xrSbsUiDepthStep,
                    onSetSbsDepthStep = { step -> onCommand(CompanionCommand.SetXrSbsDepthStep(step)) },
                    touchOnly = true,
                )
            }
        }
    }
}

@Composable
internal fun InGameDeckTopBar(
    labels: List<String>,
    activePage: Int,
    isDimmed: Boolean,
    onSelectPage: (Int) -> Unit,
    onOpenAppDrawer: () -> Unit,
    onCommand: (CompanionCommand) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            labels.forEachIndexed { index, label ->
                val selected = index == activePage
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier =
                        Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                            ).focusProperties { canFocus = false }
                            .pointerInput(index) { detectTapGestures { onSelectPage(index) } }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(if (selected) 7.dp else 5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color =
                            if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        maxLines = 1,
                    )
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompanionAppsButton(onClick = onOpenAppDrawer)
            CompanionPowerPills(isDimmed = isDimmed, onCommand = onCommand)
        }
    }
}

@Composable
private fun OledMutedArtCard(
    game: GameItem?,
    oledShiftEnabled: Boolean,
    telemetry: DeviceTelemetrySnapshot,
    retroArchStatus: RetroArchStatus,
) {
    var shiftStep by remember { mutableIntStateOf(0) }
    LaunchedEffect(oledShiftEnabled) {
        if (!oledShiftEnabled) {
            shiftStep = 0
            return@LaunchedEffect
        }
        while (true) {
            delay(60_000L)
            shiftStep = (shiftStep + 1) % 4
        }
    }
    val offsetX =
        when (shiftStep) {
            1 -> 3
            2 -> 0
            3 -> -3
            else -> 0
        }
    val offsetY =
        when (shiftStep) {
            0 -> -3
            1 -> 0
            2 -> 3
            else -> 0
        }
    val timeText =
        remember(telemetry.batteryPercent, telemetry.watts) {
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(ConsoleScreenChrome.TileCornerRadius))
                .background(Color.Black),
    ) {
        val artUrl = game?.effectiveCover ?: game?.effectiveHero
        if (!artUrl.isNullOrBlank()) {
            AsyncImage(
                model = artUrl,
                contentDescription = game?.title,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .offset { IntOffset(offsetX, offsetY) }
                        .alpha(0.42f),
            )
        }
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)),
                        ),
                    ),
        )
        OledMutedArtFooter(
            game = game,
            timeText = timeText,
            telemetry = telemetry,
            retroArchStatus = retroArchStatus,
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(14.dp),
        )
    }
}

@Composable
private fun OledMutedArtFooter(
    game: GameItem?,
    timeText: String,
    telemetry: DeviceTelemetrySnapshot,
    retroArchStatus: RetroArchStatus,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = game?.title ?: stringResource(R.string.ui_active_session),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val fpsPart =
            telemetry.fps?.let { "${it.roundToInt()} FPS" }
                ?: if (retroArchStatus.state != RetroArchPlayState.OFFLINE) retroArchStatus.state.name else "Live"
        val wattsFormatted = String.format(Locale.US, "%.1fW", telemetry.watts)
        val tempFormatted = String.format(Locale.US, "%.0f°C", telemetry.batteryTempC)
        Text(
            text = "$timeText • ${telemetry.batteryPercent}% • $wattsFormatted • $tempFormatted • $fpsPart",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun CompanionAppsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
        modifier = modifier.focusProperties { canFocus = false },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Apps,
                contentDescription = stringResource(R.string.ui_open_companion_apps),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(R.string.ui_apps),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun TelemetryDashboardCard(
    telemetry: DeviceTelemetrySnapshot,
    retroArchStatus: RetroArchStatus,
    retroArchPort: Int,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TelemetryTile(
                title = stringResource(R.string.ui_power_thermal),
                primary = String.format(Locale.US, "%.1f W", telemetry.watts),
                secondary = "${telemetry.batteryPercent}% • ${String.format(Locale.US, "%.1f°C", telemetry.batteryTempC)}",
                modifier = Modifier.weight(1f).fillMaxSize(),
            )
            TelemetryTile(
                title = stringResource(R.string.ui_cpu_clusters),
                primary =
                    telemetry.cpuFreqMhz.maxOrNull()?.let { "$it MHz max" }
                        ?: stringResource(R.string.companion_deck_telemetry_restricted),
                secondary =
                    if (telemetry.cpuFreqMhz.isNotEmpty()) {
                        telemetry.cpuFreqMhz.take(4).joinToString(" / ") { "$it" }
                    } else {
                        stringResource(R.string.companion_deck_telemetry_sysfs_restricted)
                    },
                modifier = Modifier.weight(1f).fillMaxSize(),
            )
        }
        Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TelemetryTile(
                title = stringResource(R.string.ui_memory),
                primary = "${telemetry.ramUsedMb} MB",
                secondary = "of ${telemetry.ramTotalMb} MB RAM",
                modifier = Modifier.weight(1f).fillMaxSize(),
            )
            TelemetryTile(
                title = stringResource(R.string.companion_deck_telemetry_fps_gpu),
                primary =
                    telemetry.fps?.let { "${it.roundToInt()} FPS" }
                        ?: if (telemetry.elevatedActive) {
                            stringResource(R.string.companion_deck_telemetry_waiting)
                        } else {
                            "Root/Shizuku"
                        },
                secondary =
                    telemetry.gpuLoadPercent?.let { load ->
                        val clk = telemetry.gpuFreqMhz?.let { " @ ${it}MHz" }.orEmpty()
                        "Adreno $load%$clk"
                    } ?: (telemetry.statusNote ?: stringResource(R.string.companion_deck_telemetry_enable_gpu)),
                modifier = Modifier.weight(1f).fillMaxSize(),
            )
        }
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.ui_retroarch_udp, retroArchPort),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text =
                        when (retroArchStatus.state) {
                            RetroArchPlayState.PLAYING -> "PLAYING ${retroArchStatus.contentName}".trim()
                            RetroArchPlayState.PAUSED -> "PAUSED ${retroArchStatus.contentName}".trim()
                            RetroArchPlayState.CONTENTLESS -> stringResource(R.string.ui_contentless)
                            RetroArchPlayState.OFFLINE -> stringResource(R.string.ui_offline)
                        },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color =
                        if (retroArchStatus.state == RetroArchPlayState.PLAYING) {
                            Color(0xFF34D399)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TelemetryTile(
    title: String,
    primary: String,
    secondary: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = primary,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = secondary,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun UnearnedRaChecklistCard(
    game: GameItem?,
    achievements: List<RetroAchievementEntity>,
    onCommand: (CompanionCommand) -> Unit,
) {
    val unearned = remember(achievements) { achievements.filter { !it.isEarned && !it.isEarnedHardcore } }
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.ui_unearned_achievements, unearned.size),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            if (game != null && game.raGameId != null) {
                ConsoleTonalButton(onClick = { onCommand(CompanionCommand.RefreshRetroAchievements(game.id)) }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.ui_refresh), maxLines = 1, softWrap = false)
                }
            }
        }
        if (unearned.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text =
                            if (game?.raGameId == null) {
                                stringResource(R.string.ui_no_retroachievements_set_linked_for_this_game)
                            } else {
                                stringResource(R.string.ui_all_tracked_achievements_earned)
                            },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(unearned, key = { it.key }) { ach ->
                    RaChecklistRow(ach = ach)
                }
            }
        }
    }
}

@Composable
private fun RaChecklistRow(ach: RetroAchievementEntity) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                if (ach.badgeName.isNotBlank()) {
                    AsyncImage(
                        model = "https://media.retroachievements.org/Badge/${ach.badgeName}_lock.png",
                        contentDescription = ach.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(ach.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(
                    text = ach.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    text = stringResource(R.string.ui_pts, ach.points),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun QuickControlsCard(
    state: CompanionDisplayState,
    retroArchStatus: RetroArchStatus,
    onCommand: (CompanionCommand) -> Unit,
) {
    when {
        state.isPcStreamingSession -> PcStreamingControlsPanel(state = state, onCommand = onCommand)
        state.isRetroArchSession -> RetroArchControlsPanel(state = state, retroArchStatus = retroArchStatus, onCommand = onCommand)
        else -> GenericSessionControlsPanel(state = state, onCommand = onCommand)
    }
}

@Composable
private fun RetroArchControlsPanel(
    state: CompanionDisplayState,
    retroArchStatus: RetroArchStatus,
    onCommand: (CompanionCommand) -> Unit,
) {
    val commands = RetroArchCommand.entries
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.ui_retroarch_quick_controls_127_0_0_1, state.retroArchPort, retroArchStatus.state.name),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        commands.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { cmd ->
                    ConsoleTonalButton(
                        onClick = { onCommand(CompanionCommand.SendRetroArchCommand(cmd)) },
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    ) {
                        Text(cmd.label, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PcStreamingControlsPanel(
    state: CompanionDisplayState,
    onCommand: (CompanionCommand) -> Unit,
) {
    val pcInputReady = state.playniteBridgeConfigured
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text =
                if (pcInputReady) {
                    stringResource(R.string.ui_pc_trackpad_hotkeys_playnite_bridge_ready)
                } else {
                    stringResource(R.string.ui_pc_streaming_companion_pair_playnite_bridge_for_trackpad)
                },
            style = MaterialTheme.typography.labelSmall,
            color = if (pcInputReady) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Surface(
            shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onCommand(CompanionCommand.SendPcTrackpadDelta(dragAmount.x, dragAmount.y))
                        }
                    }.pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { onCommand(CompanionCommand.SendPcClick(rightClick = false)) },
                            onLongPress = { onCommand(CompanionCommand.SendPcClick(rightClick = true)) },
                        )
                    },
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    val trackpadHint =
                        if (pcInputReady) {
                            "Drag to Move • Tap Click • Hold Right Click"
                        } else {
                            "Pair Playnite Bridge for Trackpad"
                        }
                    Text(
                        text = trackpadHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ConsoleButton(onClick = { onCommand(CompanionCommand.WakePc) }) {
                Icon(Icons.Rounded.PowerSettingsNew, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.ui_wake_pc), maxLines = 1, softWrap = false)
            }
            ConsoleTonalButton(onClick = { onCommand(CompanionCommand.ReturnToLauncher) }) {
                Icon(Icons.Rounded.Home, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(BrandConfig.appName, maxLines = 1, softWrap = false)
            }
            if (pcInputReady) {
                PcHotkey.entries.forEach { hotkey ->
                    ConsoleOutlinedButton(onClick = { onCommand(CompanionCommand.SendPcHotkey(hotkey)) }) {
                        Text(hotkey.label, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun GenericSessionControlsPanel(
    state: CompanionDisplayState,
    onCommand: (CompanionCommand) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.ui_session_controls),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        val displayTarget =
            if (state.isInGameOnExternalDisplay) {
                "External Display #${state.activeExternalDisplayId}"
            } else {
                "Display 0"
            }
        Text(
            text = "Running ${state.activeGame?.title ?: "emulator"} on $displayTarget.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ConsoleButton(onClick = { onCommand(CompanionCommand.ReturnToLauncher) }) {
                Icon(Icons.Rounded.Home, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ui_return_to, BrandConfig.appName))
            }
            ConsoleOutlinedButton(onClick = { onCommand(CompanionCommand.ToggleBlackout) }) {
                Text(stringResource(R.string.ui_blackout_screen))
            }
        }
    }
}
