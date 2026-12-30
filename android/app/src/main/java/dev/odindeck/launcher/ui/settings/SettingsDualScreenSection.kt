package dev.odindeck.launcher.ui.settings

import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.display.ClassifiedDisplay
import dev.odindeck.launcher.core.display.DisplayRole
import dev.odindeck.launcher.core.display.DualScreenAutoYieldPolicy
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleSelectableButton
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.dualScreenSettingsItems(
    prefs: LauncherPreferences,
    detectedDisplays: List<ClassifiedDisplay>,
    form: DualScreenFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    val isEnabled = prefs.isPluginEnabled(PluginId.DUAL_SCREEN_COMPANION)
    item(key = "dual_screen_header") {
        SettingsSectionHeader(
            title = "Dual-Screen",
            subtitle = "Configure AYN Thor Pro bottom OLED companion, companion app drawer, RetroArch UDP, and auto-yield.",
        )
    }
    item(key = "dual_screen_plugin_enable") {
        ConsoleToggleRow(
            label = "Enable Dual-Screen Companion",
            checked = isEnabled,
            focusRequester = firstControlFocus,
            onCheckedChange = { enabled -> actions.onTogglePlugin(PluginId.DUAL_SCREEN_COMPANION, enabled) },
        )
    }
    if (!isEnabled) {
        item(key = "dual_screen_disabled_notice") {
            PluginDisabledNoticeCard(
                description =
                    "Dual-Screen Companion is disabled. Your RetroArch UDP port and auto-yield exclusions are preserved.",
            )
        }
        return
    }
    item(key = "dual_screen_inventory") {
        DetectedDisplaysCard(
            detectedDisplays = detectedDisplays,
            onRefreshDisplays = actions.onRefreshDisplays,
        )
    }
    item(key = "dual_screen_auto_launch") {
        ConsoleToggleRow("Auto-Launch Companion on Secondary Screen", prefs.dualScreenAutoLaunch) { enabled ->
            actions.onUpdatePrefs { it.copy(dualScreenAutoLaunch = enabled) }
        }
    }
    item(key = "dual_screen_oled_shift") {
        ConsoleToggleRow("OLED Anti-Burn-In Pixel Shift", prefs.dualScreenOledShift) { enabled ->
            actions.onUpdatePrefs { it.copy(dualScreenOledShift = enabled) }
        }
    }
    item(key = "dual_screen_blackout_idle") {
        ConsoleToggleRow("Blackout Bottom Screen When Idle", prefs.dualScreenBlackoutOnIdle) { enabled ->
            actions.onUpdatePrefs { it.copy(dualScreenBlackoutOnIdle = enabled) }
        }
    }
    item(key = "companion_return_pill") {
        ConsoleToggleRow("Companion Floating Return Pill", prefs.companionReturnPillEnabled) { enabled ->
            actions.onUpdatePrefs { it.copy(companionReturnPillEnabled = enabled) }
        }
    }
    item(key = "companion_auto_refocus_game") {
        CompanionAutoRefocusSetting(prefs = prefs, actions = actions)
    }
    item(key = "companion_overlay_permission") {
        CompanionOverlayPermissionCard(onOpenOverlaySettings = actions.onOpenOverlayPermissionSettings)
    }
    item(key = "dual_screen_override") {
        DisplayOverrideSelector(
            detectedDisplays = detectedDisplays,
            selectedOverrideId = prefs.dualScreenDisplayOverrideId,
            onSelectOverride = { id -> actions.onUpdatePrefs { it.copy(dualScreenDisplayOverrideId = id) } },
        )
    }
    item(key = "dual_screen_ra_port") {
        RetroArchUdpSettingsBlock(
            form = form,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
            onSavePort = { port -> actions.onUpdatePrefs { it.copy(dualScreenRetroArchPort = port) } },
            onTestUdp = { port -> actions.onTestRetroArchUdp(port) },
        )
    }
    item(key = "dual_screen_exclusions") {
        AutoYieldExclusionsBlock(
            prefs = prefs,
            form = form,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
            onUpdateExclusions = { next -> actions.onUpdatePrefs { it.copy(dualScreenYieldExclusions = next) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompanionAutoRefocusSetting(
    prefs: LauncherPreferences,
    actions: SettingsActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ConsoleToggleRow(
            label = "Auto-Refocus Main Screen After Companion Touch",
            checked = prefs.companionAutoRefocusGame,
        ) { enabled ->
            actions.onUpdatePrefs { it.copy(companionAutoRefocusGame = enabled) }
        }
        if (prefs.companionAutoRefocusGame) {
            val options =
                listOf(
                    350 to "0.35s (Fast)",
                    1000 to "1.0s",
                    2500 to "2.5s (Typing)",
                )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                options.forEach { (delayMs, label) ->
                    ConsoleSelectableButton(
                        selected = prefs.companionAutoRefocusDelayMs == delayMs,
                        onClick = { actions.onUpdatePrefs { it.copy(companionAutoRefocusDelayMs = delayMs) } },
                    ) {
                        Text(label)
                    }
                }
            }
        }
    }
}

@Composable
private fun CompanionOverlayPermissionCard(onOpenOverlaySettings: () -> Unit) {
    val context = LocalContext.current
    val hasOverlayPermission = Settings.canDrawOverlays(context)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text =
                    if (hasOverlayPermission) {
                        "Floating edge pill active over companion apps (drag edge tab to reposition)."
                    } else {
                        "Overlay permission not granted — using ongoing notification fallback."
                    },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!hasOverlayPermission) {
                ConsoleTonalButton(onClick = onOpenOverlaySettings) {
                    Text(stringResource(R.string.ui_grant_overlay_permission))
                }
            }
        }
    }
}

@Composable
private fun DetectedDisplaysCard(
    detectedDisplays: List<ClassifiedDisplay>,
    onRefreshDisplays: () -> Unit,
    firstControlFocus: FocusRequester? = null,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.ui_detected_displays, detectedDisplays.size),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                ConsoleTonalButton(onClick = onRefreshDisplays, focusRequester = firstControlFocus) {
                    Text(stringResource(R.string.ui_refresh))
                }
            }
            if (detectedDisplays.isEmpty()) {
                Text(
                    text = stringResource(R.string.ui_only_primary_display_active_secondary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                detectedDisplays.forEach { item ->
                    val d = item.descriptor
                    val label = d.name.ifBlank { "Display" }
                    val summary = "#${d.displayId} $label • ${d.widthPx}x${d.heightPx} @ ${d.refreshHz.toInt()}Hz • ${item.role.name}"
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color =
                            if (item.role == DisplayRole.BUILTIN_COMPANION) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DisplayOverrideSelector(
    detectedDisplays: List<ClassifiedDisplay>,
    selectedOverrideId: Int,
    onSelectOverride: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.ui_companion_display_override),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ConsoleSelectableButton(
                selected = selectedOverrideId == -1,
                onClick = { onSelectOverride(-1) },
            ) {
                Text(stringResource(R.string.ui_auto_built_in_companion))
            }
            detectedDisplays
                .filter { it.role != DisplayRole.MAIN }
                .forEach { item ->
                    val id = item.descriptor.displayId
                    ConsoleSelectableButton(
                        selected = selectedOverrideId == id,
                        onClick = { onSelectOverride(id) },
                    ) {
                        Text(stringResource(R.string.ui_display_x, id, item.descriptor.widthPx, item.descriptor.heightPx))
                    }
                }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RetroArchUdpSettingsBlock(
    form: DualScreenFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    onSavePort: (Int) -> Unit,
    onTestUdp: (Int) -> Unit,
) {
    val rawPort = form.retroArchPortText.trim().toIntOrNull()
    val parsedPort =
        if (rawPort != null && rawPort in 1024..65535) {
            rawPort
        } else {
            LauncherPreferences.DEFAULT_RETROARCH_UDP_PORT
        }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ConsoleTextField(
            fieldKey = "dual_screen_ra_port",
            value = form.retroArchPortText,
            onValueChange = { form.retroArchPortText = it },
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            label = "RetroArch UDP Network Command Port",
            placeholder = LauncherPreferences.DEFAULT_RETROARCH_UDP_PORT.toString(),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ConsoleButton(onClick = { onSavePort(parsedPort) }) {
                Text(stringResource(R.string.ui_save_port))
            }
            ConsoleTonalButton(onClick = { onTestUdp(parsedPort) }) {
                Text(stringResource(R.string.ui_test_retroarch_udp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutoYieldExclusionsBlock(
    prefs: LauncherPreferences,
    form: DualScreenFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    onUpdateExclusions: (Set<String>) -> Unit,
) {
    val defaultSlugs = DualScreenAutoYieldPolicy.DEFAULT_YIELD_SLUGS.joinToString(", ").uppercase()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.ui_auto_yield_systems_packages),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(R.string.ui_built_in_defaults_azahar_citra_melonds, defaultSlugs),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ConsoleTextField(
            fieldKey = "dual_screen_exclusion_input",
            value = form.exclusionInput,
            onValueChange = { form.exclusionInput = it },
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            label = "Add Custom Package or System Slug",
            placeholder = "e.g. com.example.emu or ps2",
            modifier = Modifier.fillMaxWidth(),
        )
        ConsoleTonalButton(
            onClick = {
                val entry = form.exclusionInput.trim().lowercase()
                if (entry.isNotEmpty()) {
                    onUpdateExclusions(prefs.dualScreenYieldExclusions + entry)
                    form.exclusionInput = ""
                }
            },
        ) {
            Text(stringResource(R.string.ui_add_auto_yield_exclusion))
        }
        if (prefs.dualScreenYieldExclusions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                prefs.dualScreenYieldExclusions.sorted().forEach { entry ->
                    ConsoleOutlinedButton(onClick = { onUpdateExclusions(prefs.dualScreenYieldExclusions - entry) }) {
                        Text(stringResource(R.string.ui_remove_2, entry))
                    }
                }
            }
        }
    }
}
