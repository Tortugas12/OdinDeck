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
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.core.plugin.DiscoveredExternalPlugin
import dev.odindeck.launcher.core.plugin.ExternalPluginStatus
import dev.odindeck.launcher.core.plugin.PluginManifest
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton

internal fun LazyListScope.pluginsSettingsItems(
    prefs: LauncherPreferences,
    externalPlugins: List<DiscoveredExternalPlugin>,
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
    item(key = "plugins_external_header") {
        SettingsSectionHeader(
            title = "External APK Plugins (dev.odindeck.PLUGIN)",
            subtitle = "Companion apps that extend ${BrandConfig.appName} over a secure bound-service bridge.",
        )
    }
    item(key = "plugins_external_refresh") {
        ConsoleTonalButton(
            onClick = actions.onRefreshExternalPlugins,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Refresh External Plugins")
        }
    }
    if (externalPlugins.isEmpty()) {
        item(key = "plugins_external_empty") {
            Text(
                text = "No external plugin APKs installed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        itemsIndexed(externalPlugins, key = { _, plugin -> "external:${plugin.packageName}" }) { _, plugin ->
            ExternalPluginCard(
                plugin = plugin,
                enabled = prefs.isExternalPluginEnabled(plugin.manifest.id),
                onToggle = { checked -> actions.onToggleExternalPlugin(plugin.manifest.id, checked) },
            )
        }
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

@Composable
private fun ExternalPluginCard(
    plugin: DiscoveredExternalPlugin,
    enabled: Boolean,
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
                label = plugin.manifest.name,
                checked = enabled,
                onCheckedChange = onToggle,
            )
            Text(
                text = plugin.manifest.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val statusLabel =
                when {
                    !enabled -> "Disabled"
                    plugin.status == ExternalPluginStatus.BOUND -> "Bound"
                    plugin.status == ExternalPluginStatus.ERROR -> "Error: ${plugin.lastError.orEmpty()}"
                    else ->
                        plugin.status.name
                            .lowercase()
                            .replaceFirstChar { it.uppercase() }
                }
            Text(
                text = "${plugin.packageName} • v${plugin.manifest.versionName} • $statusLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
