package dev.odindeck.launcher.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.ui.ConsoleTab
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.util.Date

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

@Composable
fun ConsoleHudBar(
    activeTab: ConsoleTab,
    isSyncing: Boolean,
    activeDownloadCount: Int,
    onSelectTab: (ConsoleTab) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    visibleTabs: List<ConsoleTab> = PluginRegistry.visibleTabs(PluginId.DEFAULT_UPGRADE_ENABLED),
    tailscaleConnected: Boolean = false,
    showTailscaleBadge: Boolean = true,
    scrapeProgress: LibraryScrapeProgress = LibraryScrapeProgress(),
    scrapeProgressFlow: StateFlow<LibraryScrapeProgress>? = null,
    mediaStateFlow: StateFlow<MediaSessionSnapshot>? = null,
    onPrevTab: () -> Unit = {},
    onNextTab: () -> Unit = {},
    onOpenAppDrawer: () -> Unit = {},
    onOpenGlobalSearch: () -> Unit = {},
    onOpenQuickDrawer: () -> Unit = {},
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
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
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
                onSelectTab = onSelectTab,
                onPrevTab = onPrevTab,
                onNextTab = onNextTab,
                onOpenAppDrawer = onOpenAppDrawer,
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
                onOpenGlobalSearch = onOpenGlobalSearch,
                onOpenQuickDrawer = onOpenQuickDrawer,
                onOpenSettings = onOpenSettings,
            )
        }
    }
}

@Composable
private fun TabStrip(
    activeTab: ConsoleTab,
    visibleTabs: List<ConsoleTab>,
    isCompactPortrait: Boolean,
    onSelectTab: (ConsoleTab) -> Unit,
    onPrevTab: () -> Unit,
    onNextTab: () -> Unit,
    onOpenAppDrawer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier,
    ) {
        HudTouchIconButton(
            icon = Icons.Rounded.Apps,
            contentDescription = "Apps",
            onClick = onOpenAppDrawer,
        )
        if (!isCompactPortrait) {
            HudShoulderChip(label = "L1", onClick = onPrevTab)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()),
        ) {
            visibleTabs.forEach { tab ->
                val selected = tab == activeTab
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
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                } else {
                                    Color.Transparent
                                },
                            ).focusProperties { canFocus = false }
                            .pointerInput(tab) { detectTapGestures { onSelectTab(tab) } }
                            .padding(horizontal = if (isCompactPortrait) 4.dp else 6.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium,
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
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary),
                                        ),
                                    ),
                        )
                    }
                }
            }
        }
        if (!isCompactPortrait) {
            HudShoulderChip(label = "R1", onClick = onNextTab)
        }
    }
}

@Composable
private fun HudShoulderChip(
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier =
            Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(6.dp))
                .focusProperties { canFocus = false }
                .pointerInput(label, onClick) { detectTapGestures { onClick() } },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
        )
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
    onOpenGlobalSearch: () -> Unit,
    onOpenQuickDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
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
            onOpenQuickDrawer = onOpenQuickDrawer,
        )
        if (status.tailscaleConnected) {
            TailscaleHudBadge(compact = isCompactPortrait)
        }
        if (!isCompactPortrait) {
            Icon(
                imageVector = if (status.wifiConnected) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                contentDescription = if (status.wifiConnected) "Wi-Fi Connected" else "Offline",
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
                    contentDescription = "Battery",
                    tint =
                        when {
                            status.isCharging -> Color(0xFF34D399)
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
            icon = Icons.Rounded.Search,
            contentDescription = "Search",
            onClick = onOpenGlobalSearch,
        )
        HudTouchIconButton(
            icon = Icons.Rounded.Tune,
            contentDescription = "Quick Console",
            onClick = onOpenQuickDrawer,
        )
        HudTouchIconButton(
            icon = Icons.Rounded.Settings,
            contentDescription = "Settings",
            onClick = onOpenSettings,
        )
    }
}

@Composable
private fun HudMediaNowPlayingPill(
    mediaStateFlow: StateFlow<MediaSessionSnapshot>?,
    onOpenQuickDrawer: () -> Unit,
) {
    val active = mediaStateFlow?.collectAsStateWithLifecycle()?.value?.activeSession
    if (active?.isPlaying != true) return
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
        modifier =
            Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(999.dp))
                .focusProperties { canFocus = false }
                .pointerInput(onOpenQuickDrawer) { detectTapGestures { onOpenQuickDrawer() } },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = "Now Playing",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = "♪",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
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
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .minimumInteractiveComponentSize()
                .size(30.dp)
                .clip(CircleShape)
                .focusProperties { canFocus = false }
                .pointerInput(contentDescription, onClick) { detectTapGestures { onClick() } },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun TailscaleHudBadge(compact: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color(0xFF34D399).copy(alpha = 0.16f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.VpnKey,
                contentDescription = "Tailscale Connected",
                tint = Color(0xFF34D399),
                modifier = Modifier.size(12.dp),
            )
            if (!compact) {
                Text(
                    text = "TS",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF34D399),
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
