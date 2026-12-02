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
import dev.odindeck.launcher.ui.components.GamepadHint
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import dev.odindeck.launcher.ui.settings.SettingsFocusZone

internal fun resolveHintsForState(
    navState: ConsoleNavState,
    settingsFocusState: SettingsFocusState,
    filterEditingFieldKey: String?,
): List<GamepadHint> =
    when {
        navState.isSettingsOpen && settingsFocusState.editingFieldKey != null ->
            listOf(GamepadHint("BACK", "Done", GamepadAction.BACK))
        navState.isSettingsOpen && settingsFocusState.zone == SettingsFocusZone.DETAIL_PANE ->
            listOf(
                GamepadHint("CONFIRM", "Select / Edit"),
                GamepadHint("BACK", "Categories", GamepadAction.BACK),
                GamepadHint("L1", "Categories", GamepadAction.PREV_TAB, "R1", GamepadAction.NEXT_TAB),
            )
        navState.isSettingsOpen ->
            listOf(
                GamepadHint("CONFIRM", "Open"),
                GamepadHint("BACK", "Close Settings", GamepadAction.BACK),
                GamepadHint("L1", "Categories", GamepadAction.PREV_TAB, "R1", GamepadAction.NEXT_TAB),
            )
        navState.showFilterBar && filterEditingFieldKey != null ->
            listOf(GamepadHint("BACK", "Done", GamepadAction.BACK))
        navState.currentDestination is TabDestination.GameDetail ->
            listOf(
                GamepadHint("CONFIRM", "Select"),
                GamepadHint("BACK", "Back", GamepadAction.BACK),
                GamepadHint("Select", "Apps", GamepadAction.APP_DRAWER),
                GamepadHint("Start", "Quick Menu", GamepadAction.QUICK_MENU),
                GamepadHint("Home", "Home", GamepadAction.GO_HOME),
            )
        navState.currentDestination == TabDestination.Root(ConsoleTab.SYSTEMS) ->
            listOf(
                GamepadHint("CONFIRM", "Open System"),
                GamepadHint("L1", "Tabs", GamepadAction.PREV_TAB, "R1", GamepadAction.NEXT_TAB),
                GamepadHint("X", "System Options", GamepadAction.QUICK_ACTIONS),
                GamepadHint("Select", "Apps", GamepadAction.APP_DRAWER),
                GamepadHint("Start", "Quick Menu", GamepadAction.QUICK_MENU),
            )
        navState.currentDestination == TabDestination.Root(ConsoleTab.STREAMING) ->
            listOf(
                GamepadHint("CONFIRM", "Launch"),
                GamepadHint("L1", "Tabs", GamepadAction.PREV_TAB, "R1", GamepadAction.NEXT_TAB),
                GamepadHint("Select", "Apps", GamepadAction.APP_DRAWER),
                GamepadHint("Start", "Quick Menu", GamepadAction.QUICK_MENU),
            )
        navState.supportsFilterBar ->
            listOf(
                GamepadHint("CONFIRM", "Details"),
                GamepadHint("BACK", if (navState.showFilterBar) "Close Filter" else "Back", GamepadAction.BACK),
                GamepadHint("L1", "Tabs", GamepadAction.PREV_TAB, "R1", GamepadAction.NEXT_TAB),
                GamepadHint("X", "Quick Actions", GamepadAction.QUICK_ACTIONS),
                GamepadHint("Y", "Filter", GamepadAction.FILTER_BAR),
                GamepadHint("Select", "Apps", GamepadAction.APP_DRAWER),
                GamepadHint("Start", "Quick Menu", GamepadAction.QUICK_MENU),
            )
        else ->
            listOf(
                GamepadHint("CONFIRM", "Select"),
                GamepadHint("L1", "Tabs", GamepadAction.PREV_TAB, "R1", GamepadAction.NEXT_TAB),
                GamepadHint("X", "Quick Actions", GamepadAction.QUICK_ACTIONS),
                GamepadHint("Select", "Apps", GamepadAction.APP_DRAWER),
                GamepadHint("Start", "Quick Menu", GamepadAction.QUICK_MENU),
                GamepadHint("Home", "Home", GamepadAction.GO_HOME),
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
