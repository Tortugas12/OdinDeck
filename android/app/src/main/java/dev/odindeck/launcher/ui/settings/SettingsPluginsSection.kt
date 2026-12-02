package dev.odindeck.launcher.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.plugin.PluginManifest
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton

internal fun LazyListScope.pluginsSettingsItems(
    prefs: LauncherPreferences,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    item(key = "plugins_header") {
        SettingsSectionHeader(
            title = "Plugins",
            subtitle = "Enable or disable optional integrations. Disabled sources hide cleanly without deleting saved games or settings.",
        )
    }
    item(key = "plugins_core_note") {
        Surface(
            shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "Core features remain active at all times: Local ROMs, Emulators, Storage & Library, and Artwork Scrapers.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
    itemsIndexed(PluginRegistry.builtinPlugins, key = { _, plugin -> plugin.id }) { index, plugin ->
        PluginToggleCard(
            plugin = plugin,
            enabled = prefs.isPluginEnabled(plugin.id),
            focusRequester = if (index == 0) firstControlFocus else null,
            onToggle = { checked -> actions.onTogglePlugin(plugin.id, checked) },
        )
    }
    item(key = "plugins_reset_defaults") {
        ConsoleTonalButton(
            onClick = actions.onResetPluginsToDefault,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = Icons.Rounded.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text("Reset Plugins to Defaults", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun PluginToggleCard(
    plugin: PluginManifest,
    enabled: Boolean,
    focusRequester: FocusRequester?,
    onToggle: (Boolean) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ConsoleToggleRow(
                label = plugin.name,
                checked = enabled,
                focusRequester = focusRequester,
                onCheckedChange = onToggle,
            )
            Text(
                text = plugin.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val caption = listOfNotNull(plugin.category, plugin.badgeNote).joinToString(" • ")
            if (caption.isNotBlank()) {
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}
