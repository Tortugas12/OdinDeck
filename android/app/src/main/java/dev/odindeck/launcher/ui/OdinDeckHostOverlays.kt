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

data class GamepadHintBarLayout(
    val leftPinned: List<GamepadHint> = emptyList(),
    val contextual: List<GamepadHint> = emptyList(),
    val rightPinned: List<GamepadHint> = emptyList(),
) {
    val allHints: List<GamepadHint> get() = leftPinned + contextual + rightPinned
}

internal object HintBarAnchors {
    val tabNav = GamepadHint("L1", "Tabs", GamepadAction.PREV_TAB, "R1", GamepadAction.NEXT_TAB)
    val settingsNav = GamepadHint("L1", "Categories", GamepadAction.PREV_TAB, "R1", GamepadAction.NEXT_TAB)
    val globalRight =
        listOf(
            GamepadHint("Select", "Apps", GamepadAction.APP_DRAWER),
            GamepadHint("Start", "Quick Menu", GamepadAction.QUICK_MENU),
            GamepadHint("Home", "Home", GamepadAction.GO_HOME),
        )
}

internal fun resolveHintBarLayout(
    navState: ConsoleNavState,
    settingsFocusState: SettingsFocusState,
    filterEditingFieldKey: String?,
): GamepadHintBarLayout =
    when {
        navState.isSettingsOpen && settingsFocusState.editingFieldKey != null ->
            GamepadHintBarLayout(leftPinned = listOf(GamepadHint("BACK", "Done", GamepadAction.BACK)))
        navState.isSettingsOpen && settingsFocusState.zone == SettingsFocusZone.DETAIL_PANE ->
            GamepadHintBarLayout(
                leftPinned = listOf(HintBarAnchors.settingsNav),
                contextual =
                    listOf(
                        GamepadHint("CONFIRM", "Select / Edit"),
                        GamepadHint("BACK", "Categories", GamepadAction.BACK),
                    ),
            )
        navState.isSettingsOpen ->
            GamepadHintBarLayout(
                leftPinned = listOf(HintBarAnchors.settingsNav),
                contextual =
                    listOf(
                        GamepadHint("CONFIRM", "Open"),
                        GamepadHint("BACK", "Close Settings", GamepadAction.BACK),
                    ),
            )
        navState.showFilterBar && filterEditingFieldKey != null ->
            GamepadHintBarLayout(leftPinned = listOf(GamepadHint("BACK", "Done", GamepadAction.BACK)))
        navState.currentDestination is TabDestination.GameDetail ->
            GamepadHintBarLayout(
                leftPinned = listOf(GamepadHint("BACK", "Back", GamepadAction.BACK)),
                contextual = listOf(GamepadHint("CONFIRM", "Select")),
                rightPinned = HintBarAnchors.globalRight,
            )
        navState.currentDestination == TabDestination.Root(ConsoleTab.SYSTEMS) ->
            GamepadHintBarLayout(
                leftPinned = listOf(HintBarAnchors.tabNav),
                contextual =
                    listOf(
                        GamepadHint("CONFIRM", "Open System"),
                        GamepadHint("X", "System Options", GamepadAction.QUICK_ACTIONS),
                    ),
                rightPinned = HintBarAnchors.globalRight,
            )
        navState.currentDestination == TabDestination.Root(ConsoleTab.STREAMING) ->
            GamepadHintBarLayout(
                leftPinned = listOf(HintBarAnchors.tabNav),
                contextual = listOf(GamepadHint("CONFIRM", "Launch")),
                rightPinned = HintBarAnchors.globalRight,
            )
        navState.supportsFilterBar ->
            GamepadHintBarLayout(
                leftPinned = listOf(HintBarAnchors.tabNav),
                contextual =
                    buildList {
                        add(GamepadHint("CONFIRM", "Details"))
                        if (navState.showFilterBar || navState.currentDestination is TabDestination.SystemCatalog) {
                            add(
                                GamepadHint(
                                    "BACK",
                                    if (navState.showFilterBar) "Close Filter" else "Back",
                                    GamepadAction.BACK,
                                ),
                            )
                        }
                        add(GamepadHint("X", "Quick Actions", GamepadAction.QUICK_ACTIONS))
                        add(GamepadHint("Y", "Filter", GamepadAction.FILTER_BAR))
                    },
                rightPinned = HintBarAnchors.globalRight,
            )
        else ->
            GamepadHintBarLayout(
                leftPinned = listOf(HintBarAnchors.tabNav),
                contextual =
                    listOf(
                        GamepadHint("CONFIRM", "Select"),
                        GamepadHint("X", "Quick Actions", GamepadAction.QUICK_ACTIONS),
                    ),
                rightPinned = HintBarAnchors.globalRight,
            )
    }

internal fun resolveHintsForState(
    navState: ConsoleNavState,
    settingsFocusState: SettingsFocusState,
    filterEditingFieldKey: String?,
): List<GamepadHint> = resolveHintBarLayout(navState, settingsFocusState, filterEditingFieldKey).allHints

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
