package dev.odindeck.launcher.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.input.TAB_SWIPE_CAROUSEL_THRESHOLD_DP
import dev.odindeck.launcher.ui.input.horizontalTabSwipeGesture
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.util.Date
import kotlin.math.abs

internal fun resolveHudActivityLabel(
    isSyncing: Boolean,
    activeDownloadCount: Int,
    scrapeProgress: LibraryScrapeProgress,
): String? =
    when {
        activeDownloadCount > 0 -> "$activeDownloadCount DL"
        scrapeProgress.isRunning && scrapeProgress.total > 0 ->
            "Scraping ${scrapeProgress.current}/${scrapeProgress.total}"
        scrapeProgress.isRunning -> "Scraping..."
        isSyncing -> "Syncing"
        else -> null
    }

internal fun resolveCarouselTabSlots(
    visibleTabs: List<ConsoleTab>,
    activeTab: ConsoleTab,
    maxVisible: Int,
): List<ConsoleTab> {
    if (visibleTabs.isEmpty()) return emptyList()
    if (visibleTabs.size == 1) return visibleTabs
    val activeIndex = visibleTabs.indexOf(activeTab).let { if (it >= 0) it else 0 }
    if (visibleTabs.size == 2) {
        return listOf(visibleTabs[activeIndex], visibleTabs[(activeIndex + 1) % 2])
    }
    val rawCount = minOf(visibleTabs.size, maxVisible.coerceAtLeast(1))
    val slotCount = if (rawCount % 2 == 0) (rawCount - 1).coerceAtLeast(1) else rawCount
    val half = slotCount / 2
    val size = visibleTabs.size
    return (-half..half).map { offset ->
        val idx = ((activeIndex + offset) % size + size) % size
        visibleTabs[idx]
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun ConsoleHudBar(
    activeTab: ConsoleTab,
    isSyncing: Boolean,
    activeDownloadCount: Int,
    onSelectTab: (ConsoleTab) -> Unit,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
    visibleTabs: List<ConsoleTab> = PluginRegistry.visibleTabs(PluginId.DEFAULT_UPGRADE_ENABLED),
    tailscaleConnected: Boolean = false,
    showTailscaleBadge: Boolean = true,
    scrapeProgress: LibraryScrapeProgress = LibraryScrapeProgress(),
    scrapeProgressFlow: StateFlow<LibraryScrapeProgress>? = null,
    mediaStateFlow: StateFlow<MediaSessionSnapshot>? = null,
    transitionForward: Boolean = true,
    onPrevTab: () -> Unit = {},
    onNextTab: () -> Unit = {},
    onOpenAppDrawer: () -> Unit = {},
    onOpenGlobalSearch: () -> Unit = {},
    onOpenQuickDrawer: () -> Unit = {},
    onOpenMediaDrawer: () -> Unit = onOpenQuickDrawer,
) {
    val context = LocalContext.current
    val isCompactPortrait = rememberIsCompactPortrait()
    val batteryState = rememberBatteryStatus(context)
    var clockText by remember { mutableStateOf(formatCurrentTime(context)) }
    var wifiConnected by remember { mutableStateOf(isWifiConnected(context)) }

    LaunchedEffect(context) {
        while (true) {
            clockText = formatCurrentTime(context)
            wifiConnected = isWifiConnected(context)
            delay(15_000L)
        }
    }

    Surface(
        color = ConsoleGlassTokens.surfaceColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier =
            modifier
                .fillMaxWidth()
                .focusProperties {
                    canFocus = false
                    onEnter = { cancelFocusChange() }
                }.focusGroup(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isCompactPortrait) 10.dp else 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TabStrip(
                activeTab = activeTab,
                visibleTabs = visibleTabs,
                isCompactPortrait = isCompactPortrait,
                transitionForward = transitionForward,
                onSelectTab = onSelectTab,
                onPrevTab = onPrevTab,
                onNextTab = onNextTab,
                onOpenAppDrawer = onOpenAppDrawer,
                onOpenGlobalSearch = onOpenGlobalSearch,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(if (isCompactPortrait) 4.dp else 8.dp))
            SystemStatusCluster(
                status =
                    HudStatusInfo(
                        isSyncing = isSyncing,
                        activeDownloadCount = activeDownloadCount,
                        scrapeProgress = scrapeProgress,
                        scrapeProgressFlow = scrapeProgressFlow,
                        mediaStateFlow = mediaStateFlow,
                        tailscaleConnected = tailscaleConnected && showTailscaleBadge,
                        wifiConnected = wifiConnected,
                        batteryPercent = batteryState.first,
                        isCharging = batteryState.second,
                        clockText = clockText,
                    ),
                isCompactPortrait = isCompactPortrait,
                onOpenMediaDrawer = onOpenMediaDrawer,
                onOpenQuickDrawer = onOpenQuickDrawer,
            )
        }
    }
}

@Composable
private fun TabStrip(
    activeTab: ConsoleTab,
    visibleTabs: List<ConsoleTab>,
    isCompactPortrait: Boolean,
    transitionForward: Boolean,
    onSelectTab: (ConsoleTab) -> Unit,
    onPrevTab: () -> Unit,
    onNextTab: () -> Unit,
    onOpenAppDrawer: () -> Unit,
    onOpenGlobalSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val isCompactScale = isCompactPortrait || fontScale >= 1.15f
    val maxVisible = if (isCompactPortrait) 3 else 5
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isCompactScale) 4.dp else 6.dp),
        modifier = modifier,
    ) {
        HudTouchIconButton(
            icon = Icons.Rounded.Apps,
            contentDescription = stringResource(R.string.ui_apps),
            onClick = onOpenAppDrawer,
        )
        HudTouchIconButton(
            icon = Icons.Rounded.Search,
            contentDescription = stringResource(R.string.ui_search),
            onClick = onOpenGlobalSearch,
        )
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier =
                    (if (isCompactPortrait) Modifier.fillMaxWidth() else Modifier.widthIn(max = 580.dp).fillMaxWidth())
                        .horizontalTabSwipeGesture(
                            enabled = visibleTabs.size > 1,
                            onPrevTab = onPrevTab,
                            onNextTab = onNextTab,
                            thresholdDp = TAB_SWIPE_CAROUSEL_THRESHOLD_DP,
                        ),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!isCompactPortrait) {
                    HudKeycapPill(label = "L1", onClick = onPrevTab)
                    Spacer(Modifier.width(6.dp))
                }
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        val sign = if (transitionForward) 1 else -1
                        (
                            slideInHorizontally(tween(180, easing = FastOutSlowInEasing)) { sign * (it / 6) } +
                                fadeIn(tween(160))
                        ) togetherWith (
                            slideOutHorizontally(tween(140, easing = FastOutSlowInEasing)) { -sign * (it / 6) } +
                                fadeOut(tween(120))
                        )
                    },
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f),
                    label = "hud_tab_carousel",
                ) { currentActive ->
                    CarouselTabRow(visibleTabs, currentActive, maxVisible, isCompactScale, onSelectTab)
                }
                if (!isCompactPortrait) {
                    Spacer(Modifier.width(6.dp))
                    HudKeycapPill(label = "R1", onClick = onNextTab)
                }
            }
        }
    }
}

@Composable
private fun CarouselTabRow(
    visibleTabs: List<ConsoleTab>,
    currentActive: ConsoleTab,
    maxVisible: Int,
    isCompactScale: Boolean,
    onSelectTab: (ConsoleTab) -> Unit,
) {
    val slots = resolveCarouselTabSlots(visibleTabs, currentActive, maxVisible)
    val centerIndex = if (slots.size == 2) 0 else slots.size / 2
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement =
            Arrangement.spacedBy(
                if (isCompactScale) 2.dp else 4.dp,
                Alignment.CenterHorizontally,
            ),
    ) {
        slots.forEachIndexed { index, tab ->
            val distance = abs(index - centerIndex)
            val itemAlpha =
                when (distance) {
                    0 -> 1f
                    1 -> 0.80f
                    else -> 0.48f
                }
            CarouselTabItem(
                tab = tab,
                selected = distance == 0,
                itemAlpha = itemAlpha,
                isCompactScale = isCompactScale,
                onClick = { onSelectTab(tab) },
            )
        }
    }
}

@Composable
private fun CarouselTabItem(
    tab: ConsoleTab,
    selected: Boolean,
    itemAlpha: Float,
    isCompactScale: Boolean,
    onClick: () -> Unit,
) {
    val textColor by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = tween(180),
        label = "tab_text",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .alpha(itemAlpha)
                .clip(ConsoleGlassTokens.PillShape)
                .background(
                    if (selected) {
                        ConsoleGlassTokens.selectedPillSurfaceColor()
                    } else {
                        Color.Transparent
                    },
                ).let { mod ->
                    if (selected) {
                        mod.border(BorderStroke(1.dp, ConsoleGlassTokens.borderBrush()), ConsoleGlassTokens.PillShape)
                    } else {
                        mod
                    }
                }.focusProperties { canFocus = false }
                .pointerInput(tab) { detectTapGestures { onClick() } }
                .padding(horizontal = if (isCompactScale) 7.dp else 9.dp, vertical = 5.dp),
    ) {
        Text(
            text = tab.label,
            style = if (isCompactScale) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
            softWrap = false,
        )
        if (selected) {
            Spacer(Modifier.height(2.dp))
            Box(
                modifier =
                    Modifier
                        .width(22.dp)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(ConsoleGlassTokens.accentGradientBrush()),
            )
        }
    }
}

@Composable
private fun HudKeycapPill(
    label: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(8.dp))
                .focusProperties { canFocus = false }
                .pointerInput(label, onClick) { detectTapGestures { onClick() } }
                .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = ConsoleGlassTokens.primaryAccent().copy(alpha = 0.14f),
            border = BorderStroke(1.dp, ConsoleGlassTokens.primaryAccent().copy(alpha = 0.45f)),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = ConsoleGlassTokens.primaryAccent(),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
    }
}

private data class HudStatusInfo(
    val isSyncing: Boolean,
    val activeDownloadCount: Int,
    val scrapeProgress: LibraryScrapeProgress,
    val scrapeProgressFlow: StateFlow<LibraryScrapeProgress>?,
    val mediaStateFlow: StateFlow<MediaSessionSnapshot>?,
    val tailscaleConnected: Boolean,
    val wifiConnected: Boolean,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val clockText: String,
)

@Composable
private fun SystemStatusCluster(
    status: HudStatusInfo,
    isCompactPortrait: Boolean,
    onOpenMediaDrawer: () -> Unit,
    onOpenQuickDrawer: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isCompactPortrait) 4.dp else 7.dp),
    ) {
        HudActivityBadge(
            isSyncing = status.isSyncing,
            activeDownloadCount = status.activeDownloadCount,
            scrapeProgress = status.scrapeProgress,
            scrapeProgressFlow = status.scrapeProgressFlow,
            compact = isCompactPortrait,
        )
        HudMediaNowPlayingPill(
            mediaStateFlow = status.mediaStateFlow,
            onOpenMediaDrawer = onOpenMediaDrawer,
        )
        if (status.tailscaleConnected) {
            TailscaleHudBadge(compact = isCompactPortrait)
        }
        if (!isCompactPortrait) {
            Icon(
                imageVector = if (status.wifiConnected) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                contentDescription =
                    if (status.wifiConnected) {
                        stringResource(R.string.ui_wi_fi_connected)
                    } else {
                        stringResource(R.string.ui_offline_2)
                    },
                tint =
                    if (status.wifiConnected) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                modifier = Modifier.size(16.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(
                    imageVector = if (status.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryFull,
                    contentDescription = stringResource(R.string.ui_battery),
                    tint =
                        when {
                            status.isCharging -> dev.odindeck.launcher.ui.theme.LocalOdinSemanticColors.current.statusCompleted
                            status.batteryPercent in 1..20 -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (status.batteryPercent >= 0) "${status.batteryPercent}%" else "--%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = status.clockText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        HudTouchIconButton(
            icon = Icons.Rounded.Tune,
            contentDescription = stringResource(R.string.ui_menu),
            onClick = onOpenQuickDrawer,
        )
    }
}

@Composable
private fun HudMediaNowPlayingPill(
    mediaStateFlow: StateFlow<MediaSessionSnapshot>?,
    onOpenMediaDrawer: () -> Unit,
) {
    val active = mediaStateFlow?.collectAsStateWithLifecycle()?.value?.activeSession
    if (active?.isPlaying != true) return
    Surface(
        shape = ConsoleGlassTokens.PillShape,
        color = ConsoleGlassTokens.selectedPillSurfaceColor(),
        border = BorderStroke(1.dp, ConsoleGlassTokens.borderBrush()),
        modifier =
            Modifier
                .minimumInteractiveComponentSize()
                .clip(ConsoleGlassTokens.PillShape)
                .focusProperties { canFocus = false }
                .pointerInput(onOpenMediaDrawer) { detectTapGestures { onOpenMediaDrawer() } },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = stringResource(R.string.ui_now_playing),
                tint = ConsoleGlassTokens.primaryAccent(),
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = "♪",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun HudActivityBadge(
    isSyncing: Boolean,
    activeDownloadCount: Int,
    scrapeProgress: LibraryScrapeProgress,
    scrapeProgressFlow: StateFlow<LibraryScrapeProgress>?,
    compact: Boolean = false,
) {
    val effectiveScrape =
        scrapeProgressFlow?.collectAsStateWithLifecycle()?.value ?: scrapeProgress
    val activityLabel = resolveHudActivityLabel(isSyncing, activeDownloadCount, effectiveScrape)
    if (activityLabel != null) {
        val activityIcon =
            when {
                activeDownloadCount > 0 -> Icons.Rounded.Download
                effectiveScrape.isRunning -> Icons.Rounded.ImageSearch
                else -> Icons.Rounded.Sync
            }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = if (compact) 6.dp else 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = activityIcon,
                    contentDescription = activityLabel,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(14.dp),
                )
                if (!compact) {
                    Text(
                        text = activityLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun HudTouchIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = ConsoleGlassTokens.PillShape,
        color = ConsoleGlassTokens.pillSurfaceColor(),
        border = BorderStroke(1.dp, ConsoleGlassTokens.primaryAccent().copy(alpha = 0.45f)),
        modifier =
            Modifier
                .minimumInteractiveComponentSize()
                .clip(ConsoleGlassTokens.PillShape)
                .focusProperties { canFocus = false }
                .pointerInput(contentDescription, onClick) { detectTapGestures { onClick() } },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = ConsoleGlassTokens.primaryAccent(),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun TailscaleHudBadge(compact: Boolean = false) {
    val onlineAccent = dev.odindeck.launcher.ui.theme.LocalOdinSemanticColors.current.statusCompleted
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = onlineAccent.copy(alpha = 0.16f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.VpnKey,
                contentDescription = stringResource(R.string.ui_tailscale_connected),
                tint = onlineAccent,
                modifier = Modifier.size(12.dp),
            )
            if (!compact) {
                Text(
                    text = stringResource(R.string.ui_ts),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = onlineAccent,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun rememberBatteryStatus(context: Context): Pair<Int, Boolean> {
    var percent by remember { mutableIntStateOf(-1) }
    var charging by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    ctx: Context?,
                    intent: Intent?,
                ) {
                    if (intent == null) return
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    if (level >= 0) {
                        percent = ((level * 100f) / scale).toInt().coerceIn(0, 100)
                    }
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    charging =
                        status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL
                }
            }
        val sticky = runCatching { context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        if (sticky != null) receiver.onReceive(context, sticky)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return percent to charging
}

private fun formatCurrentTime(context: Context): String =
    runCatching { DateFormat.getTimeFormat(context).format(Date()) }.getOrDefault("--:--")

private fun isWifiConnected(context: Context): Boolean =
    runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }.getOrDefault(false)
