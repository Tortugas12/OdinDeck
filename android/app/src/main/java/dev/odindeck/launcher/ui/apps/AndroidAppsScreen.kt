package dev.odindeck.launcher.ui.apps

import android.graphics.drawable.Drawable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.ui.AppsDrawerActions
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.ConsoleTextButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.motion.OdinDeckMotion
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.theme.LocalThemePack

private const val APPS_SCREEN_KEY = "tab:APPS"

@Composable
fun AndroidAppsScreen(
    apps: List<InstalledAppItem>,
    initialCategory: AppCategory?,
    actions: AppsDrawerActions,
    modifier: Modifier = Modifier,
    onFocusApp: (InstalledAppItem?) -> Unit = {},
    externalMenuApp: InstalledAppItem? = null,
    onRequestAppOptions: ((InstalledAppItem) -> Unit)? = null,
    onDismissExternalMenu: () -> Unit = {},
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

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                .padding(top = ConsoleScreenChrome.ScreenTopPadding),
    ) {
        ConsoleTabHeader(
            title = "$heading (${visibleApps.size})",
            subtitle = "Press A to launch, or X / long-press to move folders or pin to Home.",
            trailingContent = {
                FilterChip(
                    selected = showHidden,
                    onClick = { showHidden = !showHidden },
                    label = { Text(if (showHidden) "Showing Hidden" else "Show Hidden") },
                    leadingIcon = {
                        Icon(
                            if (showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    modifier = Modifier.focusProperties { canFocus = false },
                )
            },
        )
        Spacer(Modifier.height(10.dp))
        CategoryFilterBar(
            apps = apps,
            selectedCategory = selectedCategory,
            showHidden = showHidden,
            onSelectCategory = { selectedCategory = it },
        )
        Spacer(Modifier.height(12.dp))

        if (visibleApps.isEmpty()) {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.Apps,
                title = "No Apps in $heading",
                message = "No installed apps match this category. Switch filters above or toggle Show Hidden.",
                primaryActionLabel = if (selectedCategory != null) "Show All Apps" else null,
                onPrimaryAction = if (selectedCategory != null) ({ selectedCategory = null }) else null,
            )
        } else {
            AppsGrid(
                apps = visibleApps,
                onLaunchApp = actions.onLaunchApp,
                onOpenOptions = openOptions,
                onFocusApp = onFocusApp,
            )
        }
    }

    activeMenuApp?.let { target ->
        AppOptionsDialog(
            app = target,
            onDismiss = closeOptions,
            onTogglePin = {
                actions.onTogglePin(target.packageName)
                closeOptions()
            },
            onToggleHidden = {
                actions.onToggleHidden(target.packageName)
                closeOptions()
            },
            onSelectCategory = { category ->
                actions.onSetCategory(target.packageName, category)
                closeOptions()
            },
        )
    }
}

@Composable
private fun AppsGrid(
    apps: List<InstalledAppItem>,
    onLaunchApp: (String) -> Unit,
    onOpenOptions: (InstalledAppItem) -> Unit,
    onFocusApp: (InstalledAppItem?) -> Unit,
) {
    val pack = LocalThemePack.current
    val focusMemory = LocalFocusMemoryStore.current
    val saved = remember { focusMemory.get(APPS_SCREEN_KEY) }
    val gridState =
        rememberLazyGridState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    DisposableEffect(gridState) {
        onDispose {
            focusMemory.recordScroll(
                APPS_SCREEN_KEY,
                gridState.firstVisibleItemIndex,
                gridState.firstVisibleItemScrollOffset,
            )
        }
    }
    val targetIndex = remember(apps) { focusMemory.resolveTargetIndex(APPS_SCREEN_KEY, apps.map { it.packageName }) }
    val initialFocus = remember { FocusRequester() }
    RequestInitialFocus(focusRequester = initialFocus, key = apps.size, enabled = apps.isNotEmpty())

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(pack.gridColumns),
        contentPadding = ConsoleScreenChrome.GridContentPadding,
        horizontalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        verticalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(apps, key = { _, a -> a.packageName }) { index, app ->
            CleanAppTile(
                app = app,
                onLaunch = { onLaunchApp(app.packageName) },
                onOpenOptions = { onOpenOptions(app) },
                onFocused = {
                    focusMemory.recordFocus(APPS_SCREEN_KEY, app.packageName)
                    onFocusApp(app)
                },
                focusRequester = if (index == targetIndex) initialFocus else null,
                modifier = Modifier.animateItem(),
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
) {
    val allCount = InstalledAppsRepository.filterApps(apps, null, showHidden).size
    LazyRow(
        contentPadding = ConsoleScreenChrome.RowContentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            ConsoleFilterChip(
                selected = selectedCategory == null,
                onClick = { onSelectCategory(null) },
                label = { Text("All ($allCount)") },
            )
        }
        AppCategory.entries.forEach { category ->
            val count = InstalledAppsRepository.filterApps(apps, category, showHidden).size
            item(key = category.name) {
                ConsoleFilterChip(
                    selected = selectedCategory == category,
                    onClick = { onSelectCategory(category) },
                    label = { Text("${category.shortLabel} ($count)") },
                )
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
    val pack = LocalThemePack.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) onFocused()
    }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.055f else 1f,
        animationSpec = OdinDeckMotion.focusScaleSpring,
        label = "app_tile_scale",
    )
    val cornerRadius = ConsoleScreenChrome.CardCornerRadius

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.consoleClickable(
                    interactionSource = interactionSource,
                    onClick = onLaunch,
                    onLongClick = onOpenOptions,
                    focusRequester = focusRequester,
                ),
    ) {
        Surface(
            shape = RoundedCornerShape(cornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = pack.surfaceOpacity),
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
            Box(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                if (app.isPinned) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = "Pinned",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.TopStart).size(15.dp),
                    )
                }
                IconButton(
                    onClick = onOpenOptions,
                    modifier = Modifier.align(Alignment.TopEnd).size(26.dp).focusProperties { canFocus = false },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "App Options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppIconBadge(icon = app.icon, label = app.label, size = 48.dp)
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun AppIconBadge(
    icon: Drawable?,
    label: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val bitmap =
        remember(icon) {
            icon?.let { runCatching { it.toBitmap(width = 96, height = 96).asImageBitmap() }.getOrNull() }
        }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = label,
            modifier = modifier.size(size).clip(RoundedCornerShape(12.dp)),
        )
    } else {
        Box(
            modifier =
                modifier
                    .size(size)
                    .clip(RoundedCornerShape(12.dp))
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
private fun AppOptionsDialog(
    app: InstalledAppItem,
    onDismiss: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleHidden: () -> Unit,
    onSelectCategory: (AppCategory) -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val primaryFocus = rememberDialogInitialFocusRequester(app.packageName)
    AlertDialog(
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
                Text("Folder Category", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        Text(if (app.isPinned) "Unpin from Home" else "Pin to Home")
                    }
                    ConsoleOutlinedButton(onClick = onToggleHidden) {
                        Text(if (app.isHidden) "Unhide" else "Hide")
                    }
                }
            }
        },
        confirmButton = {
            ConsoleTextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
