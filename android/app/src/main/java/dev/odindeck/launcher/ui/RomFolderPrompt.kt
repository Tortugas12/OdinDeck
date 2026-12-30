package dev.odindeck.launcher.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewModelScope
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleTextButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Remembers the game that can't be downloaded or opened until a ROM folder is chosen, first while
 * the question is on screen and then while the system folder picker is open.
 */
internal class RomFolderPrompt {
    data class Request(
        val game: GameItem,
        val launchIn3dSbs: Boolean?,
    )

    private val mutableRequest = MutableStateFlow<Request?>(null)

    @Volatile
    private var waiting: Request? = null

    val request: StateFlow<Request?> = mutableRequest.asStateFlow()

    fun request(
        game: GameItem,
        launchIn3dSbs: Boolean?,
    ) {
        mutableRequest.value = Request(game, launchIn3dSbs)
    }

    fun accept() {
        waiting = mutableRequest.value
        mutableRequest.value = null
    }

    fun dismiss() {
        mutableRequest.value = null
    }

    fun takeWaiting(): Request? = waiting.also { waiting = null }
}

/** Called after the system folder picker closes. Continues the game that was waiting for a ROM folder. */
internal fun LauncherViewModel.onRomFolderPicked(chosen: Boolean) {
    val waiting = romFolderPrompt.takeWaiting()
    if (!chosen) return
    waiting?.let { launchGame(it.game, onLaunchIntent = {}, launchIn3dSbs = it.launchIn3dSbs) }
    viewModelScope.launch(ioDispatcher) {
        val summary = launchCoordinator.privateRomMover.moveAll()
        if (summary.failed > 0) {
            postBanner("Couldn't move ${summary.failed} downloaded games to your ROM folder.", isError = true)
        } else if (summary.moved > 0) {
            postBanner("Moved ${summary.moved} downloaded games to your ROM folder.")
        }
    }
}

@Composable
internal fun RomFolderDialog(
    gameTitle: String,
    isDownloaded: Boolean,
    onChoose: () -> Unit,
    onDismiss: () -> Unit,
) {
    val primaryFocus = rememberDialogInitialFocusRequester(gameTitle)
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(LocalSwapNintendoButtons.current, onDismiss),
        title = { Text(stringResource(R.string.ui_choose_a_rom_folder)) },
        text = {
            Text(
                if (isDownloaded) {
                    "$gameTitle is in OdinDeck's private storage, where emulators can't open it. " +
                        "Choose a folder for your games and it will be moved there."
                } else {
                    "Emulators can only open games in a shared folder. " +
                        "Choose where to keep your games, and $gameTitle will start downloading."
                },
            )
        },
        confirmButton = {
            ConsoleButton(onClick = onChoose, focusRequester = primaryFocus) { Text(stringResource(R.string.ui_choose_folder)) }
        },
        dismissButton = { ConsoleTextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_not_now)) } },
    )
}
