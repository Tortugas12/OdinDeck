package dev.odindeck.launcher.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.BuildConfig
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.StorageSystemBreakdown
import dev.odindeck.launcher.core.storage.SaveStorageDiagnostics
import dev.odindeck.launcher.data.emulator.ResolvedEmulator
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleSelectableButton
import dev.odindeck.launcher.ui.components.ConsoleStepperRow
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.systems.SystemIconBadge

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.storageSettingsItems(
    prefs: LauncherPreferences,
    diagnostics: SaveStorageDiagnostics,
    storageBreakdown: List<StorageSystemBreakdown> = emptyList(),
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    item(key = "storage_header") {
        SettingsSectionHeader(
            title = "Storage & Library",
            subtitle = "Select your ROM, BIOS, and theme folders using standard Android folder permissions.",
        )
    }
    item(key = "storage_paths") {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "ROM Folder: ${prefs.baseRomDisplayName.ifBlank { "Not selected" }}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    text = "BIOS Folder: ${prefs.baseBiosDisplayName.ifBlank { "Not selected" }}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
    item(key = "storage_pick_buttons") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleTonalButton(onClick = actions.onPickRomFolder, focusRequester = firstControlFocus) {
                Text("Select ROM Folder")
            }
            ConsoleTonalButton(onClick = actions.onPickBiosFolder) { Text("Select BIOS Folder") }
            ConsoleTonalButton(onClick = actions.onPickThemesFolder) { Text("Select Themes Folder") }
        }
    }
    item(key = "storage_scan_buttons") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(onClick = actions.onScanLocalRoms) { Text("Scan Local ROMs") }
            ConsoleTonalButton(onClick = actions.onOpenBiosManager) { Text("Browse RomM BIOS") }
        }
    }
    item(key = "storage_flat_bios") {
        ConsoleToggleRow("Flat BIOS Folder Layout (no console subfolders)", prefs.biosFlatLayout) { v ->
            actions.onUpdatePrefs { it.copy(biosFlatLayout = v) }
        }
    }
    item(key = "storage_root_saves") {
        ConsoleToggleRow("Use Root Access for Protected Game Saves", prefs.allowRootSaves) { v ->
            actions.onUpdatePrefs { it.copy(allowRootSaves = v) }
        }
    }
    item(key = "storage_shizuku_saves") {
        ConsoleToggleRow("Use Shizuku for Protected Game Saves", prefs.allowShizukuSaves) { v ->
            actions.onUpdatePrefs { it.copy(allowShizukuSaves = v) }
        }
    }
    item(key = "storage_diag") {
        Text(
            text =
                "Save Bridge Mode: ${diagnostics.activeLockedTier.name} " +
                    "(Root: ${if (diagnostics.rootGranted) "Ready" else "Off"}, " +
                    "Shizuku: ${if (diagnostics.shizukuAvailable) "Ready" else "Off"})",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    smartStorageBreakdownItems(storageBreakdown = storageBreakdown, onOffloadSystem = actions.onOffloadSystemRoms)
}

private fun LazyListScope.smartStorageBreakdownItems(
    storageBreakdown: List<StorageSystemBreakdown>,
    onOffloadSystem: (String) -> Unit,
) {
    item(key = "smart_storage_header") {
        SettingsSectionHeader(
            title = "Smart Storage Manager",
            subtitle = "Per-console local ROM footprint. Offload ROM deletes local files while keeping saves & playtime.",
        )
    }
    if (storageBreakdown.isEmpty()) {
        item(key = "smart_storage_empty") {
            Text(
                text = "No locally installed ROMs detected.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    itemsIndexed(storageBreakdown, key = { _, entry -> "stor_${entry.canonicalSlug}" }) { _, entry ->
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SystemIconBadge(slug = entry.canonicalSlug, customIconPath = null, size = 32.dp)
                androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                    Text(entry.platformName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    val sizeLabel = if (entry.totalBytes > 0L) ParsingUtils.formatByteSize(entry.totalBytes) else "Size unknown"
                    Text(
                        text = "${entry.installedCount} installed • $sizeLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ConsoleOutlinedButton(onClick = { onOffloadSystem(entry.canonicalSlug) }) {
                    Text("Offload ROM")
                }
            }
        }
    }
}

internal fun LazyListScope.emulatorsSettingsItems(
    emulators: List<ResolvedEmulator>,
    firstControlFocus: FocusRequester,
) {
    val installedCount = emulators.count { it.isInstalled }
    item(key = "emu_header") {
        SettingsSectionHeader(
            title = "Emulators",
            subtitle = "$installedCount of ${emulators.size} supported emulators installed on this device.",
        )
    }
    itemsIndexed(emulators, key = { _, item -> "emu_${item.spec.id}" }) { index, item ->
        EmulatorStatusRow(
            item = item,
            focusRequester = if (index == 0) firstControlFocus else null,
        )
    }
}

@Composable
private fun EmulatorStatusRow(
    item: ResolvedEmulator,
    focusRequester: FocusRequester?,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .consoleClickable(
                    interactionSource = interactionSource,
                    onClick = {},
                    focusRequester = focusRequester,
                ),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .consoleFocusRing(
                        isFocused = focused,
                        cornerRadius = 12.dp,
                        primaryColor = MaterialTheme.colorScheme.primary,
                        secondaryColor = MaterialTheme.colorScheme.secondary,
                    ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(item.spec.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    text = if (item.isInstalled) "Installed" else "Not Installed",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (item.isInstalled) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.appearanceSettingsItems(
    prefs: LauncherPreferences,
    themes: List<ThemePack>,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    item(key = "app_header") {
        SettingsSectionHeader(
            title = "Appearance & Audio",
            subtitle = "Customize theme colors, game tile badges, background blur, and console feedback.",
        )
    }
    item(key = "app_themes") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            themes.forEachIndexed { index, pack ->
                ConsoleSelectableButton(
                    selected = prefs.activeThemeId == pack.id,
                    onClick = { actions.onSelectTheme(pack) },
                    focusRequester = if (index == 0) firstControlFocus else null,
                ) { Text(pack.name) }
            }
        }
    }
    item(key = "app_tile_badge") {
        ConsoleToggleRow(
            label = "Show System Icon on Game Tiles",
            checked = prefs.showSystemBadgeOnTiles,
            focusRequester = if (themes.isEmpty()) firstControlFocus else null,
            onCheckedChange = { v -> actions.onUpdatePrefs { it.copy(showSystemBadgeOnTiles = v) } },
        )
    }
    appearanceLayoutAndIconItems(prefs = prefs, actions = actions)
    item(key = "app_blur") {
        ConsoleStepperRow(
            label = "Background Blur: ${prefs.heroBlurDp.toInt()} dp",
            fraction = (prefs.heroBlurDp / 32f).coerceIn(0f, 1f),
            onDecrement = { actions.onUpdatePrefs { it.copy(heroBlurDp = (it.heroBlurDp - 2f).coerceAtLeast(0f)) } },
            onIncrement = { actions.onUpdatePrefs { it.copy(heroBlurDp = (it.heroBlurDp + 2f).coerceAtMost(32f)) } },
        )
    }
    item(key = "app_dim") {
        ConsoleStepperRow(
            label = "Background Dimming: ${(prefs.heroDimAlpha * 100).toInt()}%",
            fraction = prefs.heroDimAlpha.coerceIn(0f, 1f),
            onDecrement = { actions.onUpdatePrefs { it.copy(heroDimAlpha = (it.heroDimAlpha - 0.05f).coerceAtLeast(0.25f)) } },
            onIncrement = { actions.onUpdatePrefs { it.copy(heroDimAlpha = (it.heroDimAlpha + 0.05f).coerceAtMost(0.92f)) } },
        )
    }
    item(key = "app_haptics") {
        ConsoleToggleRow("Haptic Feedback", prefs.hapticsEnabled) { v ->
            actions.onUpdatePrefs { it.copy(hapticsEnabled = v) }
        }
    }
    item(key = "app_sfx") {
        ConsoleToggleRow("UI Sound Effects", prefs.sfxEnabled) { v ->
            actions.onUpdatePrefs { it.copy(sfxEnabled = v) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.appearanceLayoutAndIconItems(
    prefs: LauncherPreferences,
    actions: SettingsActions,
) {
    item(key = "app_icon_pack_label") {
        Text(
            text = "System Icon Pack",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
    item(key = "app_icon_pack") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            dev.odindeck.launcher.ui.systems.SystemIconPack.entries.forEach { pack ->
                ConsoleSelectableButton(
                    selected = prefs.systemIconPack.equals(pack.id, ignoreCase = true),
                    onClick = { actions.onUpdatePrefs { it.copy(systemIconPack = pack.id) } },
                ) { Text(pack.label) }
            }
        }
    }
    item(key = "app_layout_label") {
        Text(
            text = "Library Layout",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
    item(key = "app_layout_mode") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleSelectableButton(
                selected = prefs.libraryLayoutMode == LauncherPreferences.LIBRARY_LAYOUT_GRID,
                onClick = { actions.onUpdatePrefs { it.copy(libraryLayoutMode = LauncherPreferences.LIBRARY_LAYOUT_GRID) } },
            ) { Text("Grid") }
            ConsoleSelectableButton(
                selected = prefs.libraryLayoutMode == LauncherPreferences.LIBRARY_LAYOUT_SINGLE_ROW,
                onClick = {
                    actions.onUpdatePrefs { it.copy(libraryLayoutMode = LauncherPreferences.LIBRARY_LAYOUT_SINGLE_ROW) }
                },
            ) { Text("Single Row") }
        }
    }
    item(key = "app_grid_columns") {
        val colStep = (LauncherPreferences.MAX_GRID_COLUMNS - LauncherPreferences.MIN_GRID_COLUMNS).toFloat()
        ConsoleStepperRow(
            label = "Grid Columns: ${prefs.gridColumns}",
            fraction = ((prefs.gridColumns - LauncherPreferences.MIN_GRID_COLUMNS) / colStep).coerceIn(0f, 1f),
            onDecrement = {
                actions.onUpdatePrefs {
                    it.copy(
                        gridColumns =
                            (it.gridColumns - 1).coerceIn(
                                LauncherPreferences.MIN_GRID_COLUMNS,
                                LauncherPreferences.MAX_GRID_COLUMNS,
                            ),
                    )
                }
            },
            onIncrement = {
                actions.onUpdatePrefs {
                    it.copy(
                        gridColumns =
                            (it.gridColumns + 1).coerceIn(
                                LauncherPreferences.MIN_GRID_COLUMNS,
                                LauncherPreferences.MAX_GRID_COLUMNS,
                            ),
                    )
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.systemSettingsItems(
    prefs: LauncherPreferences,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    item(key = "sys_header") {
        SettingsSectionHeader(
            title = "System & Device",
            subtitle = "Configure controller layout, startup tab, default launcher role, and Android settings.",
        )
    }
    item(key = "sys_ab_swap") {
        ConsoleToggleRow(
            label = "Swap A / B Buttons (Nintendo Layout)",
            checked = prefs.swapNintendoButtons,
            focusRequester = firstControlFocus,
            onCheckedChange = { v -> actions.onUpdatePrefs { it.copy(swapNintendoButtons = v) } },
        )
    }
    item(key = "sys_startup_label") {
        Text(
            text = "Default Startup Tab",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
    item(key = "sys_startup_tabs") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            dev.odindeck.launcher.core.plugin.PluginRegistry
                .visibleTabs(prefs.enabledPluginIds)
                .forEach { tab ->
                    ConsoleSelectableButton(
                        selected = prefs.defaultStartupTab.equals(tab.name, ignoreCase = true),
                        onClick = { actions.onUpdatePrefs { it.copy(defaultStartupTab = tab.name) } },
                    ) { Text(tab.label) }
                }
        }
    }
    item(key = "sys_device_actions") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleTonalButton(onClick = actions.onRequestHomeRole) { Text("Set OdinDeck as Default Home") }
            ConsoleButton(onClick = actions.onOpenDeviceSettings) { Text("Open Android Device Settings") }
        }
    }
    item(key = "sys_version") {
        Text(
            text = "OdinDeck v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
