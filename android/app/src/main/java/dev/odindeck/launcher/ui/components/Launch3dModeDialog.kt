package dev.odindeck.launcher.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons

internal fun formatSbsResolutionLabel(
    widthPx: Int,
    heightPx: Int,
): String =
    if (widthPx > 0 && heightPx > 0) {
        "$widthPx×$heightPx"
    } else {
        "3840×1200"
    }

/** Pre-launch 2D (default) vs 3D SBS chooser shown when XR glasses are connected and the game is 3D-capable. */
@Composable
fun Launch3dModeDialog(
    game: GameItem,
    onLaunch: (use3dSbs: Boolean, rememberChoice: Boolean) -> Unit,
    onDismiss: () -> Unit,
    sbsResolutionLabel: String = "3840×1200",
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val primaryFocus = rememberDialogInitialFocusRequester(game.id)
    val isCompactWidth = LocalConfiguration.current.screenWidthDp < COMPACT_PORTRAIT_BREAKPOINT_DP
    var rememberChoice by remember(game.id) { mutableStateOf(false) }
    val widthModifier =
        if (isCompactWidth) {
            Modifier.fillMaxWidth(0.92f).widthIn(max = 520.dp)
        } else {
            Modifier.fillMaxWidth(0.62f).widthIn(min = 420.dp, max = 520.dp)
        }
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = widthModifier.consoleDialogKeys(swapNintendo, onDismiss),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = stringResource(R.string.ui_choose_display_mode, game.title),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 2.dp),
            ) {
                ConsoleButton(
                    onClick = { onLaunch(false, rememberChoice) },
                    focusRequester = primaryFocus,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.ui_launch_in_2d_default))
                }
                ConsoleTonalButton(
                    onClick = { onLaunch(true, rememberChoice) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.ui_launch_in_3d_sbs, sbsResolutionLabel))
                }
                ConsoleToggleRow(
                    label = stringResource(R.string.ui_remember_choice_for_this_game),
                    checked = rememberChoice,
                    onCheckedChange = { rememberChoice = it },
                )
            }
        },
        confirmButton = { ConsoleTextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_cancel)) } },
    )
}
