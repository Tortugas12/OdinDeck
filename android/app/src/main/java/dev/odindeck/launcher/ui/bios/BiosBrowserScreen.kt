package dev.odindeck.launcher.ui.bios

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.romm.BiosFileItem
import dev.odindeck.launcher.ui.BiosActions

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

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        BiosHeaderRow(
            biosFolderDisplayName = biosFolderDisplayName,
            onPickBiosFolder = actions.onPickBiosFolder,
            onRefresh = actions.onRefresh,
            onBack = actions.onBack,
        )
        Spacer(Modifier.height(12.dp))

        if (biosFolderDisplayName.isBlank()) {
            BiosFolderPromptCard(onPickBiosFolder = actions.onPickBiosFolder)
            Spacer(Modifier.height(12.dp))
        }

        if (platforms.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedPlatform == null,
                        onClick = { actions.onSelectPlatform(null) },
                        label = { Text("All Systems (${items.size})") },
                    )
                }
                items(platforms) { plat ->
                    FilterChip(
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
            onDownload = actions.onDownload,
            onDeleteLocal = actions.onDeleteLocal,
        )
    }
}

@Composable
private fun BiosHeaderRow(
    biosFolderDisplayName: String,
    onPickBiosFolder: () -> Unit,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalIconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text("RomM BIOS Manager", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = "Manual downloads only • Folder: ${biosFolderDisplayName.ifBlank { "Unset" }}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onPickBiosFolder) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("BIOS Folder")
            }
            FilledTonalIconButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh BIOS List")
            }
        }
    }
}

@Composable
private fun BiosFolderPromptCard(onPickBiosFolder: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Select a Base BIOS Folder", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                Text(
                    "Choose a SAF folder so manually downloaded BIOS files are saved cleanly for your emulators.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.width(12.dp))
            Button(onClick = onPickBiosFolder) { Text("Pick Folder") }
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
    onDownload: (BiosFileItem) -> Unit,
    onDeleteLocal: (BiosFileItem) -> Unit,
) {
    when {
        isLoading && filtered.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        !errorMessage.isNullOrBlank() && filtered.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
            }
        }
        filtered.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "No BIOS files reported by RomM.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        else -> {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(filtered, key = { it.id }) { item ->
                    BiosFileRow(
                        item = item,
                        isDownloading = item.id in downloadingIds,
                        hasBiosFolder = hasBiosFolder,
                        onDownload = { onDownload(item) },
                        onDeleteLocal = { onDeleteLocal(item) },
                    )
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
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.fileName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    if (item.isVerified) {
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = "Verified",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (item.isDownloadedLocally) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Downloaded",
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
            Spacer(Modifier.width(12.dp))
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
                        Text("Missing", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                    }
                }
                item.isDownloadedLocally -> {
                    OutlinedButton(onClick = onDeleteLocal) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Delete Local")
                    }
                }
                else -> {
                    Button(onClick = onDownload, enabled = hasBiosFolder) {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download")
                    }
                }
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
