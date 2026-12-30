package dev.odindeck.launcher.ui.apps

import android.graphics.drawable.Drawable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.ui.AppsDrawerActions
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleGlassPill
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTextButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.consoleFocusGradientBrush
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.components.resolveEffectiveGridColumns
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.scrollToTopOnFocus
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.motion.OdinDeckMotion
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val APPS_DRAWER_KEY = "drawer:APPS"
internal const val APP_DRAWER_ICON_SIZE_DP = 56
internal const val APP_DRAWER_ROW_SPACING_DP = 6
internal const val APP_DRAWER_HEADER_MIN_HEIGHT_DP = 42

internal fun computeAppDrawerThreeRowHeightDp(twoLineLabels: Boolean = true): Int {
    val labelHeightDp = if (twoLineLabels) 32 else 16
    val tileHeightDp = 4 + APP_DRAWER_ICON_SIZE_DP + 4 + labelHeightDp // 96dp (2-line) or 80dp (1-line)
    val gridPaddingDp = 4 + 8 // top + bottom
    return gridPaddingDp + (2 * APP_DRAWER_ROW_SPACING_DP) + (3 * tileHeightDp)
}

@Composable
fun AppDrawerContent(
    apps: List<InstalledAppItem>,
    initialCategory: AppCategory?,
    actions: AppsDrawerActions,
    modifier: Modifier = Modifier,
    gridColumns: Int = 4,
    onFocusApp: (InstalledAppItem?) -> Unit = {},
    externalMenuApp: InstalledAppItem? = null,
    onRequestAppOptions: ((InstalledAppItem) -> Unit)? = null,
    onDismissExternalMenu: () -> Unit = {},
    initialFocusRequester: FocusRequester? = null,
    renderOptionsDialogInline: Boolean = true,
) {
    var selectedCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    var showHidden by remember { mutableStateOf(false) }
    var localMenuApp by remember { mutableStateOf<InstalledAppItem?>(null) }
    val activeMenuApp = externalMenuApp ?: localMenuApp
    val openOptions: (InstalledAppItem) -> Unit = { app ->
        if (onRequestAppOptions != null) onRequestAppOptions(app) else localMenuApp = app
    }
    val closeOptions: () -> Unit = {
        localMenuApp = null
        onDismissExternalMenu()
    }

    val visibleApps =
        remember(apps, selectedCategory, showHidden) {
            InstalledAppsRepository.filterApps(apps, selectedCategory, includeHidden = showHidden)
        }
    val heading = selectedCategory?.displayName ?: "Apps"

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .focusGroup()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            AppDrawerHeader(
                heading = heading,
                count = visibleApps.size,
                apps = apps,
                selectedCategory = selectedCategory,
                showHidden = showHidden,
                onSelectCategory = { selectedCategory = it },
                firstChipFocusRequester = if (visibleApps.isEmpty()) initialFocusRequester else null,
                onToggleShowHidden = { showHidden = !showHidden },
                onClose = actions.onBack,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            Spacer(Modifier.height(4.dp))

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (visibleApps.isEmpty()) {
                    ConsoleEmptyStateCard(
                        icon = Icons.Rounded.Apps,
                        title = "No Apps in $heading",
                        message = "No installed apps match this category. Switch filters above or toggle Show Hidden.",
                        primaryActionLabel = if (selectedCategory != null) "Show All Apps" else null,
                        onPrimaryAction = if (selectedCategory != null) ({ selectedCategory = null }) else null,
                    )
                } else {
                    val effectiveCols =
                        resolveEffectiveGridColumns(gridColumns, isCompactPortrait = rememberIsCompactPortrait()).coerceAtMost(4)
                    AppsGrid(
                        apps = visibleApps,
                        gridColumns = effectiveCols,
                        onLaunchApp = actions.onLaunchApp,
                        onOpenOptions = openOptions,
                        onFocusApp = onFocusApp,
                        externalInitialFocus = initialFocusRequester,
                    )
                }
            }
            val swapNintendo = dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons.current
            val confirmGlyph =
                dev.odindeck.launcher.ui.components
                    .resolveHintButtonLabel("CONFIRM", swapNintendo)
            val backGlyph =
                dev.odindeck.launcher.ui.components
                    .resolveHintButtonLabel("BACK", swapNintendo)
            Text(
                text = stringResource(R.string.ui_launch_x_options_l3_close, confirmGlyph, backGlyph),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp, start = 6.dp, end = 6.dp, bottom = 0.dp),
            )
        }

        if (renderOptionsDialogInline && activeMenuApp != null) {
            AppOptionsDialog(
                app = activeMenuApp,
                onDismiss = closeOptions,
                onTogglePin = { actions.onTogglePin(activeMenuApp.packageName).also { closeOptions() } },
                onToggleHidden = { actions.onToggleHidden(activeMenuApp.packageName).also { closeOptions() } },
                onSelectCategory = { cat -> actions.onSetCategory(activeMenuApp.packageName, cat).also { closeOptions() } },
            )
        }
    }
}

@Composable
private fun AppDrawerHeader(
    heading: String,
    count: Int,
    apps: List<InstalledAppItem>,
    selectedCategory: AppCategory?,
    showHidden: Boolean,
    onSelectCategory: (AppCategory?) -> Unit,
    firstChipFocusRequester: FocusRequester?,
    onToggleShowHidden: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = APP_DRAWER_HEADER_MIN_HEIGHT_DP.dp).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$heading ($count)",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(modifier = Modifier.weight(1f)) {
            CategoryFilterBar(
                apps = apps,
                selectedCategory = selectedCategory,
                showHidden = showHidden,
                onSelectCategory = onSelectCategory,
                firstChipFocusRequester = firstChipFocusRequester,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val showHiddenInteraction = remember { MutableInteractionSource() }
            val showHiddenFocused by showHiddenInteraction.collectIsFocusedAsState()
            Surface(
                onClick = onToggleShowHidden,
                shape = CircleShape,
                color = Color.Transparent,
                border = if (showHiddenFocused) BorderStroke(2.dp, consoleFocusGradientBrush()) else null,
                interactionSource = showHiddenInteraction,
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        contentDescription =
                            if (showHidden) {
                                stringResource(R.string.ui_hide_hidden_apps)
                            } else {
                                stringResource(R.string.ui_show_hidden_apps)
                            },
                        tint = if (showHidden) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(48.dp).focusProperties { canFocus = false },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.ui_close_app_drawer),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun AppsGrid(
    apps: List<InstalledAppItem>,
    gridColumns: Int,
    onLaunchApp: (String) -> Unit,
    onOpenOptions: (InstalledAppItem) -> Unit,
    onFocusApp: (InstalledAppItem?) -> Unit,
    externalInitialFocus: FocusRequester? = null,
) {
    val focusMemory = LocalFocusMemoryStore.current
    val saved = remember { focusMemory.get(APPS_DRAWER_KEY) }
    val gridState =
        rememberLazyGridState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    DisposableEffect(gridState) {
        onDispose {
            focusMemory.recordScroll(
                APPS_DRAWER_KEY,
                gridState.firstVisibleItemIndex,
                gridState.firstVisibleItemScrollOffset,
            )
        }
    }
    val appKeys = remember(apps) { apps.map { it.packageName } }
    val targetIndex = remember(appKeys) { focusMemory.resolveTargetIndex(APPS_DRAWER_KEY, appKeys) }
    val internalFocus = remember { FocusRequester() }
    val initialFocus = externalInitialFocus ?: internalFocus
    if (externalInitialFocus == null) {
        RequestInitialFocus(focusRequester = initialFocus, key = "drawer:APPS", enabled = apps.isNotEmpty(), restoreWithStageEpoch = false)
    }

    val coroutineScope = rememberCoroutineScope()
    val topRowScrollMod =
        Modifier.scrollToTopOnFocus(
            isScrolledPastTop = {
                shouldScrollToHeaderOnUp(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
            },
            onScrollToTop = { coroutineScope.launch { gridState.animateScrollToItem(0) } },
        )

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(gridColumns),
        contentPadding = PaddingValues(top = 4.dp, bottom = 8.dp, start = 4.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        verticalArrangement = Arrangement.spacedBy(APP_DRAWER_ROW_SPACING_DP.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(apps, key = { _, a -> a.packageName }) { index, app ->
            CleanAppTile(
                app = app,
                onLaunch = { onLaunchApp(app.packageName) },
                onOpenOptions = { onOpenOptions(app) },
                onFocused = {
                    focusMemory.recordFocus(APPS_DRAWER_KEY, app.packageName)
                    onFocusApp(app)
                },
                focusRequester = if (index == targetIndex) initialFocus else null,
                modifier = Modifier.animateItem().let { if (index < gridColumns) it.then(topRowScrollMod) else it },
            )
        }
    }
}

@Composable
private fun CategoryFilterBar(
    apps: List<InstalledAppItem>,
    selectedCategory: AppCategory?,
    showHidden: Boolean,
    onSelectCategory: (AppCategory?) -> Unit,
    firstChipFocusRequester: FocusRequester? = null,
) {
    val allCount =
        remember(apps, showHidden) {
            InstalledAppsRepository.filterApps(apps, null, showHidden).size
        }
    val categoryCounts =
        remember(apps, showHidden) {
            AppCategory.entries.associateWith { category ->
                InstalledAppsRepository.filterApps(apps, category, showHidden).size
            }
        }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            ConsoleGlassPill(
                selected = selectedCategory == null,
                onClick = { onSelectCategory(null) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = if (firstChipFocusRequester != null) Modifier.focusRequester(firstChipFocusRequester) else Modifier,
            ) {
                Text(stringResource(R.string.ui_all, allCount), style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
        AppCategory.entries.forEach { category ->
            val count = categoryCounts[category] ?: 0
            item(key = category.name) {
                ConsoleGlassPill(
                    selected = selectedCategory == category,
                    onClick = { onSelectCategory(category) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text("${category.shortLabel} ($count)", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun CleanAppTile(
    app: InstalledAppItem,
    onLaunch: () -> Unit,
    onOpenOptions: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    focusRequester: FocusRequester? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) onFocused()
    }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.06f else 1f,
        animationSpec = OdinDeckMotion.focusScaleSpring,
        label = "app_tile_scale",
    )
    val squircleShape = RoundedCornerShape(percent = 26)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.consoleClickable(
                    cornerRadius = 15.dp,
                    interactionSource = interactionSource,
                    onClick = onLaunch,
                    onLongClick = onOpenOptions,
                    focusRequester = focusRequester,
                ),
    ) {
        Box(
            modifier = Modifier.size(APP_DRAWER_ICON_SIZE_DP.dp),
            contentAlignment = Alignment.Center,
        ) {
            AppIconBadge(
                icon = app.icon,
                label = app.label,
                size = APP_DRAWER_ICON_SIZE_DP.dp,
                clipShape = squircleShape,
                modifier =
                    Modifier.consoleFocusRing(
                        isFocused = focused,
                        cornerRadius = 15.dp,
                        primaryColor = MaterialTheme.colorScheme.primary,
                        secondaryColor = MaterialTheme.colorScheme.secondary,
                    ),
            )
            if (app.isPinned) {
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = stringResource(R.string.ui_pinned),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(9.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = app.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun AppIconBadge(
    icon: Drawable?,
    label: String,
    size: Dp,
    modifier: Modifier = Modifier,
    clipShape: Shape = RoundedCornerShape(percent = 26),
) {
    val bitmap by
        produceState<ImageBitmap?>(initialValue = null, key1 = icon) {
            value =
                icon?.let { drawable ->
                    withContext(Dispatchers.Default) {
                        runCatching { drawable.toBitmap(width = 128, height = 128).asImageBitmap() }.getOrNull()
                    }
                }
        }
    val resolvedBitmap = bitmap
    if (resolvedBitmap != null) {
        Image(
            bitmap = resolvedBitmap,
            contentDescription = label,
            modifier = modifier.size(size).clip(clipShape),
        )
    } else {
        Box(
            modifier =
                modifier
                    .size(size)
                    .clip(clipShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Apps,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(size * 0.55f),
            )
        }
    }
}

@Composable
internal fun AppOptionsDialog(
    app: InstalledAppItem,
    onDismiss: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleHidden: () -> Unit,
    onSelectCategory: (AppCategory) -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val primaryFocus = rememberDialogInitialFocusRequester(app.packageName)
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppIconBadge(icon = app.icon, label = app.label, size = 36.dp)
                Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.ui_folder_category),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppCategory.entries.forEach { cat ->
                        ConsoleFilterChip(
                            selected = app.category == cat,
                            onClick = { onSelectCategory(cat) },
                            label = { Text(cat.shortLabel) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ConsoleOutlinedButton(onClick = onTogglePin, focusRequester = primaryFocus) {
                        Text(if (app.isPinned) stringResource(R.string.ui_unpin_from_home) else stringResource(R.string.ui_pin_to_home))
                    }
                    ConsoleOutlinedButton(onClick = onToggleHidden) {
                        Text(if (app.isHidden) stringResource(R.string.ui_unhide) else stringResource(R.string.ui_hide))
                    }
                }
            }
        },
        confirmButton = {
            ConsoleTextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_close)) }
        },
    )
}
