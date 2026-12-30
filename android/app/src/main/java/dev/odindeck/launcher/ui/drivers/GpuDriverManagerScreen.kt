package dev.odindeck.launcher.ui.drivers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.drivers.DriverCompatibility
import dev.odindeck.launcher.data.drivers.GpuDriverInstallRecord
import dev.odindeck.launcher.data.drivers.GpuDriverRelease
import dev.odindeck.launcher.data.drivers.GpuHardwareInfo
import dev.odindeck.launcher.ui.DriverFilterTab
import dev.odindeck.launcher.ui.GpuDriverActions
import dev.odindeck.launcher.ui.GpuDriverUiState
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleHeaderIconButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.filterGpuDriverReleases
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.scrollToTopOnFocus
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun GpuDriverManagerScreen(
    state: GpuDriverUiState,
    actions: GpuDriverActions,
    modifier: Modifier = Modifier,
) {
    val visibleReleases =
        remember(state.releases, state.installHistory, state.selectedFilter, state.showUntaggedExperimental) {
            filterGpuDriverReleases(
                releases = state.releases,
                installHistory = state.installHistory,
                filter = state.selectedFilter,
                showUntagged = state.showUntaggedExperimental,
            )
        }

    val largeFontScale = LocalDensity.current.fontScale > 1.1f
    val hasModalOpen = state.pendingTargetPickerRelease != null || state.pendingSafHandoff != null || state.showFeedsEditor
    val primaryFocus = remember { FocusRequester() }
    RequestInitialFocus(
        focusRequester = primaryFocus,
        key = "gpu_driver_manager:${visibleReleases.isNotEmpty()}",
        enabled = !hasModalOpen,
    )

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                    .padding(top = ConsoleScreenChrome.ScreenTopPadding),
        ) {
            DriverHeaderSection(
                actions = actions,
                largeFontScale = largeFontScale,
                refreshFocusRequester = if (visibleReleases.isEmpty()) primaryFocus else null,
            )
            Spacer(Modifier.height(10.dp))
            GpuDetectionBanner(state.hardware, state.hasPrivilegedAccess, state.rateLimited)
            Spacer(Modifier.height(10.dp))
            DriverFilterBar(state, actions)
            if (state.isLoading) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            state.statusMessage?.let { msg ->
                Spacer(Modifier.height(6.dp))
                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(10.dp))
            DriverReleaseList(
                releases = visibleReleases,
                installHistory = state.installHistory,
                busyReleaseId = state.busyReleaseId,
                firstReleaseFocus = if (visibleReleases.isNotEmpty()) primaryFocus else null,
                actions = actions,
            )
        }

        state.pendingTargetPickerRelease?.let { release ->
            MultiTargetEmulatorPickerDialog(
                release = release,
                installedTargets = state.installedTargets,
                hasPrivilegedAccess = state.hasPrivilegedAccess,
                onConfirm = { targets -> actions.onConfirmInstallTargets(release, targets) },
                onDismiss = actions.onDismissTargetPicker,
            )
        }
        state.pendingSafHandoff?.let { handoff ->
            SafDriversHandoffDialog(
                handoff = handoff,
                onLaunchEmulator = actions.onLaunchEmulatorPackage,
                onDismiss = actions.onDismissSafHandoff,
            )
        }
        if (state.showFeedsEditor) {
            GpuDriverFeedsDialog(
                feeds = state.feeds,
                updateCadence = state.updateCadence,
                onToggleFeed = actions.onToggleFeed,
                onAddFeed = actions.onAddFeed,
                onRemoveFeed = actions.onRemoveFeed,
                onSelectUpdateCadence = actions.onSelectUpdateCadence,
                onDismiss = actions.onDismissFeedsEditor,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DriverHeaderSection(
    actions: GpuDriverActions,
    largeFontScale: Boolean,
    refreshFocusRequester: FocusRequester?,
) {
    ConsoleTabHeader(
        title = stringResource(R.string.ui_gpu_driver_manager),
        subtitle = stringResource(R.string.ui_vulkan_adrenotools_releases_etag_cached),
        onBack = actions.onBack,
        trailingContent = {
            if (!largeFontScale) {
                DriverSecondaryActionButtons(actions)
            }
            ConsoleHeaderIconButton(
                icon = Icons.Rounded.Refresh,
                contentDescription = stringResource(R.string.ui_refresh_drivers),
                onClick = actions.onRefresh,
                modifier = refreshFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier,
            )
        },
    )
    if (largeFontScale) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DriverSecondaryActionButtons(actions)
        }
    }
}

@Composable
private fun DriverSecondaryActionButtons(actions: GpuDriverActions) {
    ConsoleOutlinedButton(onClick = actions.onPickDriversFolder) {
        Text(stringResource(R.string.ui_drivers_folder))
    }
    ConsoleOutlinedButton(onClick = actions.onOpenFeedsEditor) {
        Text(stringResource(R.string.ui_github_feeds))
    }
    ConsoleOutlinedButton(onClick = actions.onPruneOld) {
        Text(stringResource(R.string.ui_prune_old))
    }
}

@Composable
private fun GpuDetectionBanner(
    hardware: GpuHardwareInfo,
    hasPrivilegedAccess: Boolean,
    rateLimited: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = hardware.renderer.ifBlank { hardware.family.displayName },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                val vulkanLabel = hardware.vulkanApiVersion?.let { " • Vulkan $it" }.orEmpty()
                val modeLabel = if (hasPrivilegedAccess) "Direct Inject (Root/Shizuku)" else "Rootless SAF Drivers/"
                Text(
                    text = "${hardware.family.displayName}$vulkanLabel • $modeLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (rateLimited) {
                Text(
                    text = stringResource(R.string.ui_github_rate_limited_cached),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun DriverFilterBar(
    state: GpuDriverUiState,
    actions: GpuDriverActions,
) {
    LazyRow(
        modifier = Modifier.focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 2.dp),
    ) {
        items(DriverFilterTab.entries) { tab ->
            ConsoleFilterChip(
                selected = state.selectedFilter == tab,
                onClick = { actions.onSelectFilter(tab) },
                label = { Text(tab.label) },
            )
        }
        item {
            ConsoleFilterChip(
                selected = state.showUntaggedExperimental,
                onClick = actions.onToggleUntagged,
                label = { Text(stringResource(R.string.ui_show_untagged_experimental)) },
            )
        }
    }
}

@Composable
private fun DriverReleaseList(
    releases: List<GpuDriverRelease>,
    installHistory: List<GpuDriverInstallRecord>,
    busyReleaseId: String?,
    firstReleaseFocus: FocusRequester?,
    actions: GpuDriverActions,
) {
    if (releases.isEmpty()) {
        Text(
            text = stringResource(R.string.ui_no_matching_gpu_drivers_found_for_this),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 16.dp),
        )
        return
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
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        itemsIndexed(releases, key = { _, release -> release.id }) { index, release ->
            val record = installHistory.firstOrNull { it.releaseId == release.id }
            Box(modifier = if (index == 0) topScrollMod else Modifier) {
                DriverReleaseCard(
                    release = release,
                    installedRecord = record,
                    isBusy = busyReleaseId == release.id,
                    primaryFocusRequester = if (index == 0) firstReleaseFocus else null,
                    onDownloadOnly = { actions.onDownloadOnly(release) },
                    onInstall = { actions.onRequestInstall(release) },
                    onUninstall = { record?.let(actions.onUninstallRecord) },
                    onRollback = { record?.let(actions.onRollbackRecord) },
                )
            }
        }
    }
}

@Composable
private fun DriverReleaseCard(
    release: GpuDriverRelease,
    installedRecord: GpuDriverInstallRecord?,
    isBusy: Boolean,
    primaryFocusRequester: FocusRequester?,
    onDownloadOnly: () -> Unit,
    onInstall: () -> Unit,
    onUninstall: () -> Unit,
    onRollback: () -> Unit,
) {
    val sizeMb = String.format(Locale.US, "%.1f MB", release.sizeBytes / (1024.0 * 1024.0))
    val badgeColor =
        when (release.compatibility) {
            DriverCompatibility.RECOMMENDED -> MaterialTheme.colorScheme.primary
            DriverCompatibility.COMPATIBLE -> MaterialTheme.colorScheme.secondary
            DriverCompatibility.UNTAGGED -> MaterialTheme.colorScheme.tertiary
            DriverCompatibility.INCOMPATIBLE -> MaterialTheme.colorScheme.error
        }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(release.assetName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                Text(
                    text = "${release.feedRepo} • ${release.tagName} • $sizeMb",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = release.compatibility.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeColor,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (installedRecord != null) {
                    if (installedRecord.rollbackZipPath != null) {
                        ConsoleOutlinedButton(onClick = onRollback) { Text(stringResource(R.string.ui_rollback)) }
                    }
                    ConsoleTonalButton(onClick = onUninstall) { Text(stringResource(R.string.ui_uninstall)) }
                }
                ConsoleOutlinedButton(onClick = onDownloadOnly, enabled = !isBusy) {
                    Text(stringResource(R.string.ui_download))
                }
                ConsoleButton(onClick = onInstall, enabled = !isBusy, focusRequester = primaryFocusRequester) {
                    Text(stringResource(if (isBusy) R.string.ui_working else R.string.ui_install_2))
                }
            }
        }
    }
}
