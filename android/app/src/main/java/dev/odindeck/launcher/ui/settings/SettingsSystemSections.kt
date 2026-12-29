package dev.odindeck.launcher.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.BuildConfig
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.StorageSystemBreakdown
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.storage.SaveAccessTier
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
            if (prefs.isPluginEnabled(PluginId.ROMM)) {
                ConsoleTonalButton(onClick = actions.onOpenBiosManager) { Text("Browse RomM BIOS") }
            }
        }
    }
    item(key = "storage_flat_bios") {
        ConsoleToggleRow("Flat BIOS Folder Layout (no console subfolders)", prefs.biosFlatLayout) { v ->
            actions.onUpdatePrefs { it.copy(biosFlatLayout = v) }
        }
    }
    smartStorageBreakdownItems(storageBreakdown = storageBreakdown, onOffloadSystem = actions.onOffloadSystemRoms)
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.rootShizukuSettingsItems(
    prefs: LauncherPreferences,
    diagnostics: SaveStorageDiagnostics,
    firstFocus: FocusRequester,
    actions: SettingsActions,
) {
    item(key = "root_shizuku_header") {
        SettingsSectionHeader(
            title = "Root & Shizuku",
            subtitle =
                "Magisk, KernelSU, APatch root shell (libsu) and Shizuku elevated storage bridge " +
                    "for protected Android/data game saves & emulator configs.",
        )
    }
    item(key = "root_shizuku_status_card") {
        RootShizukuStatusCard(diagnostics = diagnostics)
    }
    item(key = "root_saves_toggle") {
        ConsoleToggleRow(
            label = "Use Root Access (libsu) for Protected Game Saves",
            checked = prefs.allowRootSaves,
            focusRequester = firstFocus,
            onCheckedChange = { enabled ->
                actions.onUpdatePrefs { it.copy(allowRootSaves = enabled) }
            },
        )
    }
    item(key = "shizuku_saves_toggle") {
        ConsoleToggleRow(
            label = "Use Shizuku for Protected Game Saves",
            checked = prefs.allowShizukuSaves,
            onCheckedChange = { enabled ->
                actions.onUpdatePrefs { it.copy(allowShizukuSaves = enabled) }
            },
        )
    }
    item(key = "root_shizuku_actions") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(onClick = actions.onTestRootAccess) {
                Text("Test Root Access")
            }
            ConsoleOutlinedButton(onClick = actions.onRequestShizukuPermission) {
                Text("Request Shizuku Permission")
            }
        }
    }
    item(key = "root_shizuku_unlocks_card") {
        RootShizukuUnlocksCard()
    }
}

internal fun formatSaveAccessTierLabel(tier: SaveAccessTier): String =
    when (tier) {
        SaveAccessTier.DIRECT_POSIX -> "Direct Storage (POSIX)"
        SaveAccessTier.ROOT_LIBSU -> "Root (libsu)"
        SaveAccessTier.SHIZUKU -> "Shizuku"
        SaveAccessTier.LOCKED_UNAVAILABLE -> "Unavailable (Locked)"
    }

@Composable
private fun RootShizukuStatusCard(diagnostics: SaveStorageDiagnostics) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Active Save Bridge: ${formatSaveAccessTierLabel(diagnostics.activeLockedTier)}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text =
                    "Root (Magisk/KernelSU/APatch): ${if (diagnostics.rootGranted) "Granted" else "Not Granted"}  •  " +
                        "Shizuku Binder: ${if (diagnostics.shizukuAvailable) "Ready" else "Unavailable"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text =
                    "Direct POSIX /storage/emulated/0: " +
                        if (diagnostics.directStorageAvailable) "Writable" else "Restricted",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RootShizukuUnlocksCard() {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "What Root & Shizuku Unlock",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text =
                    "• Cross-device Save Sync inside /Android/data/<emulator> without scoped-storage prompts\n" +
                        "• Automatic RetroArch & standalone emulator save-state backup/restore\n" +
                        "• Direct dual-screen display & external emulator launcher privilege fallback",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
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
    onOpenGpuDriverManager: () -> Unit = {},
) {
    val installedCount = emulators.count { it.isInstalled }
    item(key = "emu_header") {
        SettingsSectionHeader(
            title = "Emulators",
            subtitle = "$installedCount of ${emulators.size} supported emulators installed on this device.",
        )
    }
    item(key = "emu_gpu_driver_manager") {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ConsoleTonalButton(
                onClick = onOpenGpuDriverManager,
                focusRequester = firstControlFocus,
            ) {
                Text("GPU Driver Manager")
            }
            Text(
                text = "AdrenoTools / Turnip Vulkan drivers & emulator handoff",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val groups = groupEmulatorsByConsole(emulators)
    items(groups, key = { group -> "emu_cat_${group.category.name}" }) { group ->
        CollapsibleEmulatorCategoryGroup(group = group)
    }
}

@Composable
private fun CollapsibleEmulatorCategoryGroup(group: EmulatorConsoleGroup) {
    var expanded by remember(group.category) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ConsoleCategoryHeaderRow(
            group = group,
            expanded = expanded,
            onToggle = { expanded = !expanded },
        )
        if (expanded) {
            group.emulators.forEach { item ->
                EmulatorStatusRow(
                    item = item,
                    focusRequester = null,
                )
            }
        }
    }
}

@Composable
private fun ConsoleCategoryHeaderRow(
    group: EmulatorConsoleGroup,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val installedCount = group.installedCount
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .consoleClickable(
                    interactionSource = interactionSource,
                    onClick = onToggle,
                ),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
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
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = group.category.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val installedAccent = dev.odindeck.launcher.ui.theme.LocalOdinSemanticColors.current.statusCompleted
                    Text(
                        text = "$installedCount / ${group.emulators.size} installed",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (installedCount > 0) installedAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse ${group.category.title}" else "Expand ${group.category.title}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmulatorStatusRow(
    item: ResolvedEmulator,
    focusRequester: FocusRequester?,
) {
    val context = LocalContext.current
    val launchPackage = item.effectivePackage?.takeIf { item.isInstalled }
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val rowModifier =
        if (launchPackage != null) {
            Modifier
                .fillMaxWidth()
                .consoleClickable(
                    interactionSource = interactionSource,
                    onClick = {
                        context.packageManager.getLaunchIntentForPackage(launchPackage)?.let { intent ->
                            context.startActivity(intent)
                        }
                    },
                    focusRequester = focusRequester,
                )
        } else {
            Modifier.fillMaxWidth().focusProperties { canFocus = false }
        }
    Box(modifier = rowModifier) {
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
                val installedAccent = dev.odindeck.launcher.ui.theme.LocalOdinSemanticColors.current.statusCompleted
                Text(
                    text = if (item.isInstalled) "Installed" else "Not Installed",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (item.isInstalled) installedAccent else MaterialTheme.colorScheme.onSurfaceVariant,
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
        ThemeSwatchGrid(
            themes = themes,
            activeThemeId = prefs.activeThemeId,
            firstControlFocus = firstControlFocus,
            onSelectTheme = actions.onSelectTheme,
        )
    }
    item(key = "app_tile_badge") {
        ConsoleToggleRow(
            label = "Show System Icon on Game Tiles",
            checked = prefs.showSystemBadgeOnTiles,
            focusRequester = if (themes.isEmpty()) firstControlFocus else null,
            onCheckedChange = { v -> actions.onUpdatePrefs { it.copy(showSystemBadgeOnTiles = v) } },
        )
    }
    item(key = "app_quick_console_media_strip") {
        ConsoleToggleRow(
            label = "Show Audio Strip in Menu",
            checked = prefs.showQuickConsoleMediaStrip,
            onCheckedChange = { v -> actions.onUpdatePrefs { it.copy(showQuickConsoleMediaStrip = v) } },
        )
    }
    appearanceDockAndHintsItems(prefs = prefs, actions = actions)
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
    item(key = "app_bgm") {
        ConsoleToggleRow(
            label = "Ambient Console BGM",
            subtitle = "Plays looping theme music from custom theme packs (auto-pauses on game or video launch).",
            checked = prefs.bgmEnabled,
            onCheckedChange = { v -> actions.onUpdatePrefs { it.copy(bgmEnabled = v) } },
        )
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
            listOf(
                LauncherPreferences.LIBRARY_LAYOUT_GRID to "Grid",
                LauncherPreferences.LIBRARY_LAYOUT_SINGLE_ROW to "Single Row",
                LauncherPreferences.LIBRARY_LAYOUT_LIST_DETAIL to "List / Detail",
                LauncherPreferences.LIBRARY_LAYOUT_COVERFLOW to "Coverflow",
            ).forEach { (mode, label) ->
                ConsoleSelectableButton(
                    selected = prefs.libraryLayoutMode == mode,
                    onClick = { actions.onUpdatePrefs { it.copy(libraryLayoutMode = mode) } },
                ) { Text(label) }
            }
        }
    }
    appearanceTileAspectItems(prefs = prefs, actions = actions)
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
private fun LazyListScope.appearanceTileAspectItems(
    prefs: LauncherPreferences,
    actions: SettingsActions,
) {
    item(key = "app_tile_aspect_label") {
        Text(
            text = "Game Tile Aspect Ratio",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
    item(key = "app_tile_aspect") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                LauncherPreferences.TILE_ASPECT_SQUARE to "1:1 Square",
                LauncherPreferences.TILE_ASPECT_BOXART to "2:3 Boxart",
                LauncherPreferences.TILE_ASPECT_WIDE to "16:9 Wide",
            ).forEach { (ratio, label) ->
                ConsoleSelectableButton(
                    selected = prefs.tileAspectRatio == ratio,
                    onClick = { actions.onUpdatePrefs { it.copy(tileAspectRatio = ratio) } },
                ) { Text(label) }
            }
        }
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
    streamingOnlyModeSettingsItem()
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
                .visibleTabs(
                    enabledPluginIds = prefs.enabledPluginIds,
                    hasLocalMedia = false,
                    hasSeerrConfigured = dev.odindeck.launcher.core.plugin.PluginId.SEERR in prefs.enabledPluginIds,
                    hasRedumpConfigured = dev.odindeck.launcher.core.plugin.PluginId.REDUMP_IMPORTER in prefs.enabledPluginIds,
                ).forEach { tab ->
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
            ConsoleTonalButton(onClick = actions.onRequestHomeRole) { Text("Set ${BrandConfig.appName} as Default Home") }
            ConsoleButton(onClick = actions.onOpenDeviceSettings) { Text("Open Android Device Settings") }
        }
    }
    oemSecurityAndFleetItems(prefs = prefs, actions = actions)
    item(key = "sys_version") {
        Text(
            text = "${BrandConfig.appName} v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun LazyListScope.appearanceDockAndHintsItems(
    prefs: LauncherPreferences,
    actions: SettingsActions,
) {
    item(key = "sys_floating_bottom_dock") {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val dockEnabled by
            dev.odindeck.launcher.core.config.FloatingDockPrefsStore
                .enabled
                .collectAsStateWithLifecycle()
        androidx.compose.runtime.LaunchedEffect(ctx) {
            dev.odindeck.launcher.core.config.FloatingDockPrefsStore
                .ensureLoaded(ctx)
        }
        ConsoleToggleRow(
            label = "Floating Bottom Dock",
            subtitle = "Shows the touch-only Settings / Apps / Menu / Audio glass dock (moves to companion screen when active).",
            checked = dockEnabled,
            onCheckedChange = { v ->
                dev.odindeck.launcher.core.config.FloatingDockPrefsStore
                    .setEnabled(ctx, v)
            },
        )
    }
    item(key = "sys_edge_swipe_gestures") {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Navigation Dock (Edge Swipes Removed)",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text =
                    "Replaced across handhelds and tablets by the floating glass bottom dock " +
                        "so Android Back/Home gestures never conflict.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    item(key = "sys_hide_control_hints") {
        ConsoleToggleRow(
            label = "Hide Bottom Control Hints When Gamepad Connected",
            subtitle = "Hides the bottom button bar automatically while a physical controller is active.",
            checked = prefs.hideControlHintsWithGamepad,
            onCheckedChange = { v -> actions.onUpdatePrefs { it.copy(hideControlHintsWithGamepad = v) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.streamingOnlyModeSettingsItem() {
    item(key = "sys_streaming_only_mode") {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val mode by
            dev.odindeck.launcher.core.config.StreamingOnlyModeStore
                .mode
                .collectAsStateWithLifecycle()
        androidx.compose.runtime.LaunchedEffect(ctx) {
            dev.odindeck.launcher.core.config.StreamingOnlyModeStore
                .ensureLoaded(ctx)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Streaming-Only Mode",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Auto-hides empty RomM/Emulator tabs and download badges when only streaming is configured.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                dev.odindeck.launcher.core.config.StreamingOnlyMode.entries.forEach { option ->
                    ConsoleSelectableButton(
                        selected = mode == option,
                        onClick = {
                            dev.odindeck.launcher.core.config.StreamingOnlyModeStore
                                .setMode(ctx, option)
                        },
                    ) { Text(option.label) }
                }
            }
        }
    }
}
