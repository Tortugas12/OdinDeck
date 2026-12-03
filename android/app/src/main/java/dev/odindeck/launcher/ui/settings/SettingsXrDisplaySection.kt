package dev.odindeck.launcher.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleSelectableButton
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleToggleRow

private val GlancePitchOptions = listOf(-15, -22, -30)
private val GlanceDebounceOptions = listOf(150, 250, 400)
private val HandheldOptions =
    listOf(
        "Pure OLED Black" to LauncherPreferences.HANDHELD_MODE_OLED_BLACKOUT,
        "Companion Deck" to LauncherPreferences.HANDHELD_MODE_COMPANION_DECK,
    )

/** External Monitor & XR block of the "Dual-Screen & XR Display" settings section. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun XrDisplaySettingsBlock(
    prefs: LauncherPreferences,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    actions: SettingsActions,
) {
    var uuidText by remember(prefs.apolloUltraWideAppUuid) { mutableStateOf(prefs.apolloUltraWideAppUuid) }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionHeader(
            title = "External Monitor & XR",
            subtitle = "Route games to HDMI / USB-C displays and XR glasses, and tune VITURE Beast behavior.",
        )
        ConsoleToggleRow("Auto-Route to External Display", prefs.externalDisplayAutoRoute) { on ->
            actions.onUpdatePrefs { it.copy(externalDisplayAutoRoute = on) }
        }
        ConsoleToggleRow("10-Foot Couch Mode TV Scaling", prefs.couchModeTvScaling) { on ->
            actions.onUpdatePrefs { it.copy(couchModeTvScaling = on) }
        }
        Text("Handheld Screen Mode (external active)", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HandheldOptions.forEach { (label, value) ->
                ConsoleSelectableButton(
                    selected = prefs.handheldExternalScreenMode == value,
                    onClick = { actions.onUpdatePrefs { it.copy(handheldExternalScreenMode = value) } },
                ) { Text(label) }
            }
        }
        ConsoleToggleRow("UltraWide 32:9 Mode", prefs.xrUltraWideModeEnabled) { on ->
            actions.onUpdatePrefs { it.copy(xrUltraWideModeEnabled = on) }
        }
        ConsoleTextField(
            fieldKey = "xr_apollo_uuid",
            value = uuidText,
            onValueChange = { text ->
                uuidText = text
                actions.onUpdatePrefs { it.copy(apolloUltraWideAppUuid = text.trim()) }
            },
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            label = "Apollo 32:9 App UUID",
            placeholder = "Auto-detect when blank",
        )
        ConsoleToggleRow("Glance-Down Dimming", prefs.xrGlanceDownEnabled) { on ->
            actions.onUpdatePrefs { it.copy(xrGlanceDownEnabled = on) }
        }
        Text("Trigger Pitch", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlancePitchOptions.forEach { deg ->
                ConsoleSelectableButton(
                    selected = prefs.xrGlanceDownTriggerPitchDeg == deg,
                    onClick = { actions.onUpdatePrefs { it.copy(xrGlanceDownTriggerPitchDeg = deg) } },
                ) { Text("$deg°") }
            }
        }
        Text("Debounce", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlanceDebounceOptions.forEach { ms ->
                ConsoleSelectableButton(
                    selected = prefs.xrGlanceDownDebounceMs == ms,
                    onClick = { actions.onUpdatePrefs { it.copy(xrGlanceDownDebounceMs = ms) } },
                ) { Text("$ms ms") }
            }
        }
    }
}
