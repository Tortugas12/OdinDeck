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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.core.plugin.DiscoveredExternalPlugin
import dev.odindeck.launcher.core.plugin.ExternalPluginStatus
import dev.odindeck.launcher.core.plugin.pluginComponentKey
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton

internal fun LazyListScope.externalPluginsSettingsItems(
    prefs: LauncherPreferences,
    externalPlugins: List<DiscoveredExternalPlugin>,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    item(key = "plugins_header") {
        SettingsSectionHeader(
            title = "External Plugins",
            subtitle = "Companion APK plugins (dev.odindeck.PLUGIN) that extend ${BrandConfig.appName} over a bound-service bridge.",
        )
    }
    item(key = "plugins_external_refresh") {
        ConsoleTonalButton(
            onClick = actions.onRefreshExternalPlugins,
            focusRequester = firstControlFocus,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.ui_refresh_external_plugins))
        }
    }
    if (externalPlugins.isEmpty()) {
        item(key = "plugins_external_empty") {
            PluginDisabledNoticeCard(
                description =
                    "No external plugin APKs installed. Companion plugins (such as VITURE Beast XR Plugin) " +
                        "appear here automatically once installed.",
            )
        }
    } else {
        itemsIndexed(
            externalPlugins,
            key = { _, plugin -> "external:${pluginComponentKey(plugin.packageName, plugin.serviceClassName)}" },
        ) { _, plugin ->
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
            Text(stringResource(R.string.ui_reset_integrations_to_defaults), fontWeight = FontWeight.SemiBold)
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
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
