package dev.odindeck.launcher.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.odindeck.launcher.data.saves.ConflictResolution
import dev.odindeck.launcher.data.saves.SaveConflict
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTextButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import dev.odindeck.launcher.ui.settings.SettingsFocusZone

internal fun resolveHintsForState(
    navState: ConsoleNavState,
    settingsFocusState: SettingsFocusState,
    filterEditingFieldKey: String?,
): List<Pair<String, String>> =
    when {
        navState.isSettingsOpen && settingsFocusState.editingFieldKey != null ->
            listOf("BACK" to "Done")
        navState.isSettingsOpen && settingsFocusState.zone == SettingsFocusZone.DETAIL_PANE ->
            listOf(
                "CONFIRM" to "Select / Edit",
                "BACK" to "Categories",
                "L1/R1" to "Categories",
            )
        navState.isSettingsOpen ->
            listOf(
                "CONFIRM" to "Open",
                "BACK" to "Close Settings",
                "L1/R1" to "Categories",
            )
        navState.showFilterBar && filterEditingFieldKey != null ->
            listOf("BACK" to "Done")
        navState.currentDestination is TabDestination.GameDetail ->
            listOf(
                "CONFIRM" to "Select",
                "BACK" to "Back",
                "Start" to "Settings",
            )
        navState.currentDestination == TabDestination.Root(ConsoleTab.SYSTEMS) ->
            listOf(
                "CONFIRM" to "Open System",
                "L1/R1" to "Tabs",
                "X" to "System Options",
                "Start" to "Settings",
            )
        navState.currentDestination == TabDestination.Root(ConsoleTab.STREAMING) ->
            listOf(
                "CONFIRM" to "Launch",
                "L1/R1" to "Tabs",
                "Start" to "Settings",
            )
        navState.currentDestination == TabDestination.Root(ConsoleTab.APPS) ->
            listOf(
                "CONFIRM" to "Launch",
                "L1/R1" to "Tabs",
                "X" to "App Options",
                "Start" to "Settings",
            )
        navState.supportsFilterBar ->
            listOf(
                "CONFIRM" to "Details",
                "BACK" to if (navState.showFilterBar) "Close Filter" else "Back",
                "L1/R1" to "Tabs",
                "X" to "Quick Actions",
                "Y" to "Filter",
                "Start" to "Settings",
            )
        else ->
            listOf(
                "CONFIRM" to "Select",
                "L1/R1" to "Tabs",
                "X" to "Quick Actions",
                "Start" to "Settings",
            )
    }

@Composable
internal fun ConsoleSnackbarOverlay(
    banner: StatusBanner,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Snackbar(
        containerColor =
            if (banner.isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        contentColor =
            if (banner.isError) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        modifier = modifier,
        action = { ConsoleTextButton(onClick = onDismiss) { Text("Dismiss") } },
    ) { Text(banner.message) }
}

fun selectLatestBanner(
    first: StatusBanner?,
    second: StatusBanner?,
): StatusBanner? =
    when {
        first == null -> second
        second == null -> first
        second.id >= first.id -> second
        else -> first
    }

@Composable
internal fun SaveConflictDialog(
    conflict: SaveConflict,
    onResolve: (ConflictResolution) -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val primaryFocus = rememberDialogInitialFocusRequester(conflict.slot)
    AlertDialog(
        onDismissRequest = {},
        modifier = Modifier.consoleDialogKeys(swapNintendo) {},
        title = { Text("Save Sync Conflict Detected") },
        text = {
            Text(
                "Local and server saves diverged for slot '${conflict.slot}'. " +
                    "Rolling local backups are preserved automatically. Choose which version to keep:",
            )
        },
        confirmButton = {
            ConsoleButton(
                onClick = { onResolve(ConflictResolution.BACKUP_BOTH_KEEP_LOCAL) },
                focusRequester = primaryFocus,
            ) {
                Text("Backup Both & Keep Local")
            }
        },
        dismissButton = {
            Column {
                ConsoleOutlinedButton(onClick = { onResolve(ConflictResolution.USE_SERVER) }) { Text("Use Server") }
                ConsoleTextButton(onClick = { onResolve(ConflictResolution.KEEP_LOCAL) }) { Text("Keep Local") }
            }
        },
    )
}
