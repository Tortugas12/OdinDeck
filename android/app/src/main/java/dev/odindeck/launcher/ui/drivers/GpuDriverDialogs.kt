package dev.odindeck.launcher.ui.drivers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.drivers.DriverInstallResult
import dev.odindeck.launcher.data.drivers.EmulatorDriverTarget
import dev.odindeck.launcher.data.drivers.GpuDriverFeed
import dev.odindeck.launcher.data.drivers.GpuDriverRelease
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons

@Composable
fun MultiTargetEmulatorPickerDialog(
    release: GpuDriverRelease,
    installedTargets: List<EmulatorDriverTarget>,
    hasPrivilegedAccess: Boolean,
    onConfirm: (List<EmulatorDriverTarget>) -> Unit,
    onDismiss: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    var selectedIds by remember(release.id, installedTargets) {
        mutableStateOf(installedTargets.map { it.id }.toSet())
    }
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = { Text(stringResource(R.string.ui_install, release.tagName)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text =
                        if (hasPrivilegedAccess) {
                            stringResource(R.string.ui_select_installed_emulators_for_direct_driver_injection)
                        } else {
                            stringResource(R.string.ui_root_shizuku_inactive_odindeck_will_export_to_saf)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (installedTargets.isEmpty()) {
                    Text(
                        text = stringResource(R.string.ui_no_supported_emulators_detected_you_can),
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
                            ConsoleToggleRow(
                                label = "${target.displayName} (${target.relativeDriverDir})",
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedIds =
                                        if (isChecked) {
                                            selectedIds + target.id
                                        } else {
                                            selectedIds - target.id
                                        }
                                },
                            )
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
                Text(
                    if (hasPrivilegedAccess) {
                        stringResource(R.string.ui_install_selected)
                    } else {
                        stringResource(R.string.ui_export_to_drivers)
                    },
                )
            }
        },
        dismissButton = {
            ConsoleOutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.ui_cancel))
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
    val swapNintendo = LocalSwapNintendoButtons.current
    val targetPkg = handoff.targetEmulator?.packageNames?.firstOrNull()
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = { Text(stringResource(R.string.ui_saved_to_drivers)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.ui_has_been_exported_to_your_shared_drivers, handoff.safFileName),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.ui_open_your_emulators_gpu_driver_manager_and),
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
                    Text(stringResource(R.string.ui_open, handoff.targetEmulator.displayName))
                }
            } else {
                ConsoleButton(onClick = onDismiss) {
                    Text(stringResource(R.string.ui_done))
                }
            }
        },
        dismissButton =
            if (targetPkg != null) {
                {
                    ConsoleOutlinedButton(onClick = onDismiss) {
                        Text(stringResource(R.string.ui_close))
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
    val swapNintendo = LocalSwapNintendoButtons.current
    var customRepo by remember { mutableStateOf("") }
    var editingFieldKey by remember { mutableStateOf<String?>(null) }
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = { Text(stringResource(R.string.ui_github_driver_feeds_updates)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                UpdateCadenceSelectorRow(
                    updateCadence = updateCadence,
                    onSelectUpdateCadence = onSelectUpdateCadence,
                )
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false).heightIn(max = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(feeds, key = { it.id }) { feed ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            ConsoleToggleRow(
                                label = "${feed.displayName} (${feed.ownerRepo})",
                                checked = feed.enabled,
                                modifier = Modifier.weight(1f),
                                onCheckedChange = { onToggleFeed(feed.id) },
                            )
                            if (!feed.isBuiltIn) {
                                ConsoleOutlinedButton(onClick = { onRemoveFeed(feed.id) }) {
                                    Text(stringResource(R.string.ui_remove))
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
                    ConsoleTextField(
                        fieldKey = "gpu_driver_custom_repo",
                        value = customRepo,
                        onValueChange = { customRepo = it },
                        activeEditingFieldKey = editingFieldKey,
                        onRequestEdit = { editingFieldKey = it },
                        label = "owner/repo",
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
                        Text(stringResource(R.string.ui_add))
                    }
                }
            }
        },
        confirmButton = {
            ConsoleButton(onClick = onDismiss) {
                Text(stringResource(R.string.ui_done))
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
        text = stringResource(R.string.ui_background_update_check_wi_fi),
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
