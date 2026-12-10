package dev.odindeck.launcher.ui.drivers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.drivers.DriverInstallResult
import dev.odindeck.launcher.data.drivers.EmulatorDriverTarget
import dev.odindeck.launcher.data.drivers.GpuDriverFeed
import dev.odindeck.launcher.data.drivers.GpuDriverRelease
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton

@Composable
fun MultiTargetEmulatorPickerDialog(
    release: GpuDriverRelease,
    installedTargets: List<EmulatorDriverTarget>,
    hasPrivilegedAccess: Boolean,
    onConfirm: (List<EmulatorDriverTarget>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedIds by remember(release.id, installedTargets) {
        mutableStateOf(installedTargets.mapTo(mutableSetOf()) { it.id })
    }
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Install ${release.tagName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text =
                        if (hasPrivilegedAccess) {
                            "Select installed emulators for direct driver injection:"
                        } else {
                            "Root/Shizuku inactive — OdinDeck will export to SAF Drivers/ for 1-tap emulator handoff."
                        },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (installedTargets.isEmpty()) {
                    Text(
                        text = "No supported emulators detected. You can still export the .zip to Drivers/.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(installedTargets, key = { it.id }) { target ->
                            val checked = target.id in selectedIds
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedIds =
                                            if (isChecked) {
                                                (selectedIds + target.id).toMutableSet()
                                            } else {
                                                (selectedIds - target.id).toMutableSet()
                                            }
                                    },
                                )
                                Column(modifier = Modifier.padding(start = 6.dp)) {
                                    Text(target.displayName, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        target.relativeDriverDir,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            ConsoleButton(
                onClick = {
                    val chosen = installedTargets.filter { it.id in selectedIds }
                    onConfirm(chosen)
                },
            ) {
                Text(if (hasPrivilegedAccess) "Install Selected" else "Export to Drivers/")
            }
        },
        dismissButton = {
            ConsoleOutlinedButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
fun SafDriversHandoffDialog(
    handoff: DriverInstallResult.SafFallbackRequired,
    onLaunchEmulator: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val targetPkg = handoff.targetEmulator?.packageNames?.firstOrNull()
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Saved to Drivers/") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${handoff.safFileName} has been exported to your shared Drivers/ folder.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "Open your emulator's GPU Driver Manager and select this .zip archive.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            if (targetPkg != null) {
                ConsoleButton(
                    onClick = {
                        onLaunchEmulator(targetPkg)
                        onDismiss()
                    },
                ) {
                    Text("Open ${handoff.targetEmulator.displayName}")
                }
            } else {
                ConsoleButton(onClick = onDismiss) {
                    Text("Done")
                }
            }
        },
        dismissButton =
            if (targetPkg != null) {
                {
                    ConsoleOutlinedButton(onClick = onDismiss) {
                        Text("Close")
                    }
                }
            } else {
                null
            },
    )
}

@Composable
fun GpuDriverFeedsDialog(
    feeds: List<GpuDriverFeed>,
    updateCadence: dev.odindeck.launcher.data.drivers.GpuDriverUpdateCadence =
        dev.odindeck.launcher.data.drivers.GpuDriverUpdateCadence.DAILY,
    onToggleFeed: (String) -> Unit,
    onAddFeed: (String) -> Unit,
    onRemoveFeed: (String) -> Unit,
    onSelectUpdateCadence: (dev.odindeck.launcher.data.drivers.GpuDriverUpdateCadence) -> Unit = {},
    onDismiss: () -> Unit,
) {
    var customRepo by remember { mutableStateOf("") }
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("GitHub Driver Feeds & Updates") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                UpdateCadenceSelectorRow(
                    updateCadence = updateCadence,
                    onSelectUpdateCadence = onSelectUpdateCadence,
                )
                LazyColumn(
                    modifier = Modifier.heightIn(max = 200.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(feeds, key = { it.id }) { feed ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = feed.enabled,
                                    onCheckedChange = { onToggleFeed(feed.id) },
                                )
                                Column {
                                    Text(feed.displayName, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        feed.ownerRepo,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (!feed.isBuiltIn) {
                                ConsoleOutlinedButton(onClick = { onRemoveFeed(feed.id) }) {
                                    Text("Remove")
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = customRepo,
                        onValueChange = { customRepo = it },
                        label = { Text("owner/repo") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    ConsoleTonalButton(
                        onClick = {
                            if (customRepo.contains('/')) {
                                onAddFeed(customRepo)
                                customRepo = ""
                            }
                        },
                    ) {
                        Text("Add")
                    }
                }
            }
        },
        confirmButton = {
            ConsoleButton(onClick = onDismiss) {
                Text("Done")
            }
        },
    )
}

@Composable
private fun UpdateCadenceSelectorRow(
    updateCadence: dev.odindeck.launcher.data.drivers.GpuDriverUpdateCadence,
    onSelectUpdateCadence: (dev.odindeck.launcher.data.drivers.GpuDriverUpdateCadence) -> Unit,
) {
    Text(
        text = "Background Update Check (Wi-Fi)",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        dev.odindeck.launcher.data.drivers.GpuDriverUpdateCadence.entries.forEach { cadence ->
            val label =
                when (cadence) {
                    dev.odindeck.launcher.data.drivers.GpuDriverUpdateCadence.OFF -> "Off"
                    dev.odindeck.launcher.data.drivers.GpuDriverUpdateCadence.DAILY -> "Daily"
                    dev.odindeck.launcher.data.drivers.GpuDriverUpdateCadence.WEEKLY -> "Weekly"
                }
            dev.odindeck.launcher.ui.components.ConsoleFilterChip(
                selected = updateCadence == cadence,
                onClick = { onSelectUpdateCadence(cadence) },
                label = { Text(label) },
            )
        }
    }
}
