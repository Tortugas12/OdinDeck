package dev.odindeck.launcher.ui.bios

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.romm.BiosFileItem
import dev.odindeck.launcher.ui.BiosActions
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleHeaderIconButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.scrollToTopOnFocus
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.theme.LocalThemePack
import kotlinx.coroutines.launch

private const val BIOS_SCREEN_KEY = "tab:BIOS"

@Composable
fun BiosBrowserScreen(
    items: List<BiosFileItem>,
    selectedPlatform: String?,
    biosFolderDisplayName: String,
    isLoading: Boolean,
    downloadingIds: Set<Long>,
    errorMessage: String?,
    actions: BiosActions,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) {
        if (items.isEmpty()) actions.onRefresh()
    }

    val platforms = items.map { it.platformName }.distinct().sorted()
    val filtered =
        if (selectedPlatform.isNullOrBlank()) items else items.filter { it.platformName == selectedPlatform }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                .padding(top = ConsoleScreenChrome.ScreenTopPadding),
    ) {
        ConsoleTabHeader(
            title = "BIOS",
            subtitle = "Manual downloads only • Folder: ${biosFolderDisplayName.ifBlank { "Unset" }}",
            onBack = actions.onBack,
            trailingContent = {
                if (biosFolderDisplayName.isNotBlank()) {
                    ConsoleTonalButton(onClick = actions.onPickBiosFolder) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.ui_bios_folder))
                    }
                }
                ConsoleHeaderIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.ui_refresh_bios_list),
                    onClick = actions.onRefresh,
                )
            },
        )
        Spacer(Modifier.height(12.dp))

        if (biosFolderDisplayName.isBlank()) {
            BiosFolderPromptCard(onPickBiosFolder = actions.onPickBiosFolder)
            Spacer(Modifier.height(12.dp))
        }

        if (platforms.isNotEmpty()) {
            LazyRow(
                contentPadding = ConsoleScreenChrome.RowContentPadding,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "all_systems", contentType = "platform_chip") {
                    ConsoleFilterChip(
                        selected = selectedPlatform == null,
                        onClick = { actions.onSelectPlatform(null) },
                        label = { Text(stringResource(R.string.ui_all_systems, items.size)) },
                    )
                }
                items(platforms, key = { it }, contentType = { "platform_chip" }) { plat ->
                    ConsoleFilterChip(
                        selected = selectedPlatform == plat,
                        onClick = { actions.onSelectPlatform(plat) },
                        label = { Text(plat) },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        BiosContentList(
            filtered = filtered,
            isLoading = isLoading,
            errorMessage = errorMessage,
            downloadingIds = downloadingIds,
            hasBiosFolder = biosFolderDisplayName.isNotBlank(),
            onRefresh = actions.onRefresh,
            onOpenSettings = actions.onOpenSettings,
            onDownload = actions.onDownload,
            onDeleteLocal = actions.onDeleteLocal,
        )
    }
}

@Composable
private fun BiosFolderPromptCard(onPickBiosFolder: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.ui_select_a_base_bios_folder),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    stringResource(R.string.ui_choose_a_saf_folder_so_manually_downloaded),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.width(12.dp))
            ConsoleButton(onClick = onPickBiosFolder) { Text(stringResource(R.string.ui_pick_folder)) }
        }
    }
}

@Composable
private fun BiosContentList(
    filtered: List<BiosFileItem>,
    isLoading: Boolean,
    errorMessage: String?,
    downloadingIds: Set<Long>,
    hasBiosFolder: Boolean,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onDownload: (BiosFileItem) -> Unit,
    onDeleteLocal: (BiosFileItem) -> Unit,
) {
    val focusMemory = LocalFocusMemoryStore.current
    val saved = remember { focusMemory.get(BIOS_SCREEN_KEY) }
    val listState =
        rememberLazyListState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    DisposableEffect(listState) {
        onDispose {
            focusMemory.recordScroll(
                BIOS_SCREEN_KEY,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
            )
        }
    }
    val stageRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val targetIndex =
        remember(filtered, stageRestoreEpoch) {
            focusMemory.resolveTargetIndex(BIOS_SCREEN_KEY, filtered.map { it.id.toString() })
        }
    val initialFocus = remember { FocusRequester() }
    RequestInitialFocus(focusRequester = initialFocus, key = "tab:BIOS", enabled = filtered.isNotEmpty())

    when {
        isLoading && filtered.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        !errorMessage.isNullOrBlank() && filtered.isEmpty() -> {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.Memory,
                title = stringResource(R.string.ui_bios_list_unavailable),
                message = errorMessage,
                primaryActionLabel = stringResource(R.string.ui_retry),
                onPrimaryAction = onRefresh,
                secondaryActionLabel = stringResource(R.string.ui_open_settings),
                onSecondaryAction = onOpenSettings,
            )
        }
        filtered.isEmpty() -> {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.Memory,
                title = stringResource(R.string.ui_no_bios_files),
                message = stringResource(R.string.ui_no_bios_firmware_files_were_reported_by_romm),
                primaryActionLabel = stringResource(R.string.ui_refresh),
                onPrimaryAction = onRefresh,
                secondaryActionLabel = stringResource(R.string.ui_open_settings),
                onSecondaryAction = onOpenSettings,
            )
        }
        else -> {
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
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(filtered, key = { _, item -> item.id }, contentType = { _, _ -> "bios_row" }) { index, item ->
                    Box(modifier = if (index == 0) topScrollMod else Modifier) {
                        BiosFileRow(
                            item = item,
                            isDownloading = item.id in downloadingIds,
                            hasBiosFolder = hasBiosFolder,
                            onDownload = { onDownload(item) },
                            onDeleteLocal = { onDeleteLocal(item) },
                            onFocused = { focusMemory.recordFocus(BIOS_SCREEN_KEY, item.id.toString()) },
                            focusRequester = if (index == targetIndex) initialFocus else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BiosFileRow(
    item: BiosFileItem,
    isDownloading: Boolean,
    hasBiosFolder: Boolean,
    onDownload: () -> Unit,
    onDeleteLocal: () -> Unit,
    onFocused: () -> Unit,
    focusRequester: FocusRequester?,
) {
    val pack = LocalThemePack.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) onFocused()
    }
    val cornerRadius = ConsoleScreenChrome.CardCornerRadius
    val rowAction: () -> Unit = {
        when {
            isDownloading || item.missingOnServer -> Unit
            item.isDownloadedLocally -> onDeleteLocal()
            hasBiosFolder -> onDownload()
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .consoleClickable(
                    cornerRadius = cornerRadius,
                    interactionSource = interactionSource,
                    onClick = rowAction,
                    focusRequester = focusRequester,
                ),
    ) {
        Surface(
            shape = RoundedCornerShape(cornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = pack.surfaceOpacity),
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .consoleFocusRing(
                        isFocused = focused,
                        cornerRadius = cornerRadius,
                        primaryColor = MaterialTheme.colorScheme.primary,
                        secondaryColor = MaterialTheme.colorScheme.secondary,
                    ),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BiosFileRowInfo(item = item, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                BiosRowActionBadge(
                    item = item,
                    isDownloading = isDownloading,
                    hasBiosFolder = hasBiosFolder,
                    onDownload = onDownload,
                    onDeleteLocal = onDeleteLocal,
                )
            }
        }
    }
}

@Composable
private fun BiosFileRowInfo(
    item: BiosFileItem,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.fileName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            if (item.isVerified) {
                Icon(
                    imageVector = Icons.Rounded.Verified,
                    contentDescription = stringResource(R.string.ui_verified),
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (item.isDownloadedLocally) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = stringResource(R.string.ui_downloaded),
                    tint = Color(0xFF34D399),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        val sizeLabel = formatBiosSize(item.fileSizeBytes)
        val statusLabel =
            when {
                item.missingOnServer -> "Missing on Server"
                item.isDownloadedLocally -> "Downloaded Locally"
                else -> "Not Downloaded"
            }
        Text(
            text = "${item.platformName} • $sizeLabel • $statusLabel",
            style = MaterialTheme.typography.labelMedium,
            color = if (item.missingOnServer) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BiosRowActionBadge(
    item: BiosFileItem,
    isDownloading: Boolean,
    hasBiosFolder: Boolean,
    onDownload: () -> Unit,
    onDeleteLocal: () -> Unit,
) {
    when {
        isDownloading -> CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
        item.missingOnServer -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    stringResource(R.string.ui_missing),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        item.isDownloadedLocally -> {
            OutlinedButton(
                onClick = onDeleteLocal,
                modifier = Modifier.focusProperties { canFocus = false },
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ui_delete_local))
            }
        }
        else -> {
            Button(
                onClick = onDownload,
                enabled = hasBiosFolder,
                modifier = Modifier.focusProperties { canFocus = false },
            ) {
                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ui_download))
            }
        }
    }
}

private fun formatBiosSize(bytes: Long): String =
    when {
        bytes <= 0L -> "Unknown size"
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    }
