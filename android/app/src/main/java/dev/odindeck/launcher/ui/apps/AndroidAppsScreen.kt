package dev.odindeck.launcher.ui.apps

import android.graphics.drawable.Drawable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import dev.odindeck.launcher.ui.motion.OdinDeckMotion
import dev.odindeck.launcher.ui.motion.consoleFocusRing

@Composable
fun AndroidAppsScreen(
    apps: List<InstalledAppItem>,
    initialCategory: AppCategory?,
    actions: AppsDrawerActions,
    modifier: Modifier = Modifier,
) {
    var selectedCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    var showHidden by remember { mutableStateOf(false) }
    var menuApp by remember { mutableStateOf<InstalledAppItem?>(null) }

    val visibleApps =
        remember(apps, selectedCategory, showHidden) {
            InstalledAppsRepository.filterApps(apps, selectedCategory, includeHidden = showHidden)
        }
    val heading = selectedCategory?.displayName ?: "All Android Apps"

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalIconButton(onClick = actions.onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("$heading (${visibleApps.size})", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Tap an app to launch, or open Options to move folders or pin to Home.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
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
            )
        }

        Spacer(Modifier.height(10.dp))
        CategoryFilterBar(
            apps = apps,
            selectedCategory = selectedCategory,
            showHidden = showHidden,
            onSelectCategory = { selectedCategory = it },
        )
        Spacer(Modifier.height(12.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            contentPadding = PaddingValues(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(visibleApps, key = { it.packageName }) { app ->
                CleanAppTile(
                    app = app,
                    onLaunch = { actions.onLaunchApp(app.packageName) },
                    onOpenOptions = { menuApp = app },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }

    menuApp?.let { target ->
        AppOptionsDialog(
            app = target,
            onDismiss = { menuApp = null },
            onTogglePin = {
                actions.onTogglePin(target.packageName)
                menuApp = null
            },
            onToggleHidden = {
                actions.onToggleHidden(target.packageName)
                menuApp = null
            },
            onSelectCategory = { category ->
                actions.onSetCategory(target.packageName, category)
                menuApp = null
            },
        )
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
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            FilterChip(
                selected = selectedCategory == null,
                onClick = { onSelectCategory(null) },
                label = { Text("All ($allCount)") },
            )
        }
        AppCategory.entries.forEach { category ->
            val count = InstalledAppsRepository.filterApps(apps, category, showHidden).size
            item(key = category.name) {
                FilterChip(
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
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.055f else 1f,
        animationSpec = OdinDeckMotion.focusScaleSpring,
        label = "app_tile_scale",
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier =
            modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = 16.dp,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ).onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        keyEvent.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_X
                    ) {
                        onOpenOptions()
                        true
                    } else {
                        false
                    }
                }.focusable()
                .clickable(onClick = onLaunch),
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
                modifier = Modifier.align(Alignment.TopEnd).size(26.dp),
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
    AlertDialog(
        onDismissRequest = onDismiss,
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
                        FilterChip(
                            selected = app.category == cat,
                            onClick = { onSelectCategory(cat) },
                            label = { Text(cat.shortLabel) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onTogglePin) {
                        Text(if (app.isPinned) "Unpin from Home" else "Pin to Home")
                    }
                    OutlinedButton(onClick = onToggleHidden) {
                        Text(if (app.isHidden) "Unhide" else "Hide")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
