package dev.odindeck.launcher.ui.systems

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.ui.components.PlatformCard

@Composable
fun SystemsScreen(
    platforms: List<PlatformItem>,
    onOpenPlatform: (PlatformItem) -> Unit,
    onPickSystemIcon: (PlatformItem) -> Unit,
    onResetSystemIcon: (PlatformItem) -> Unit,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var editingPlatform by remember { mutableStateOf<PlatformItem?>(null) }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "Systems",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${platforms.size} platforms • Tap icon button on any system to customize its icon",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalIconButton(onClick = onSyncNow) {
                Icon(Icons.Rounded.Sync, contentDescription = "Sync Libraries")
            }
        }

        Spacer(Modifier.height(14.dp))

        if (platforms.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "No systems detected yet.",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(onClick = onSyncNow) {
                        Text("Sync Libraries")
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 230.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(platforms, key = { it.id }) { platform ->
                    PlatformCard(
                        platform = platform,
                        onClick = { onOpenPlatform(platform) },
                        onFocused = {},
                        onEditIcon = { editingPlatform = platform },
                        modifier = Modifier.fillMaxWidth().animateItem(),
                    )
                }
            }
        }
    }

    editingPlatform?.let { target ->
        SystemIconActionDialog(
            platform = target,
            onPickCustom = {
                editingPlatform = null
                onPickSystemIcon(target)
            },
            onResetDefault = {
                editingPlatform = null
                onResetSystemIcon(target)
            },
            onDismiss = { editingPlatform = null },
        )
    }
}

@Composable
private fun SystemIconActionDialog(
    platform: PlatformItem,
    onPickCustom: () -> Unit,
    onResetDefault: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${platform.name} Icon", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Choose a custom PNG/JPG icon image from storage, or restore the themed default system icon.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onPickCustom, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Image, contentDescription = null)
                    Text("  Pick Custom Icon Image")
                }
                if (!platform.customIconPath.isNullOrBlank()) {
                    OutlinedButton(onClick = onResetDefault, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null)
                        Text("  Reset to Default Icon")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
