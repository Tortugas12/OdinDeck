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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.BuildConfig
import dev.odindeck.launcher.R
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
            title = stringResource(R.string.settings_category_storage),
            subtitle = stringResource(R.string.ui_select_your_rom_bios_and_theme_folders_using),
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
                Text(stringResource(R.string.ui_select_rom_folder))
            }
            ConsoleTonalButton(onClick = actions.onPickBiosFolder) { Text(stringResource(R.string.ui_select_bios_folder)) }
            ConsoleTonalButton(onClick = actions.onPickThemesFolder) { Text(stringResource(R.string.ui_select_themes_folder)) }
        }
    }
    item(key = "storage_scan_buttons") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(onClick = actions.onScanLocalRoms) { Text(stringResource(R.string.ui_scan_local_roms)) }
            if (prefs.isPluginEnabled(PluginId.ROMM)) {
                ConsoleTonalButton(onClick = actions.onOpenBiosManager) { Text(stringResource(R.string.ui_browse_romm_bios)) }
            }
        }
    }
    item(key = "storage_flat_bios") {
        ConsoleToggleRow(stringResource(R.string.ui_flat_bios_folder_layout_no_console_subfolders), prefs.biosFlatLayout) { v ->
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
            title = stringResource(R.string.settings_category_root_shizuku),
            subtitle =
                stringResource(R.string.ui_magisk_kernelsu_apatch_root_shell_libsu_and_shizuku),
        )
    }
    item(key = "root_shizuku_status_card") {
        RootShizukuStatusCard(diagnostics = diagnostics)
    }
    item(key = "root_saves_toggle") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_use_root_access_libsu_for_protected_game_saves),
            checked = prefs.allowRootSaves,
            focusRequester = firstFocus,
            onCheckedChange = { enabled ->
                actions.onUpdatePrefs { it.copy(allowRootSaves = enabled) }
            },
        )
    }
    item(key = "shizuku_saves_toggle") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_use_shizuku_for_protected_game_saves),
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
                Text(stringResource(R.string.ui_test_root_access))
            }
            ConsoleOutlinedButton(onClick = actions.onRequestShizukuPermission) {
                Text(stringResource(R.string.ui_request_shizuku_permission))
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
                text = stringResource(R.string.ui_active_save_bridge, formatSaveAccessTierLabel(diagnostics.activeLockedTier)),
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
                        if (diagnostics.directStorageAvailable) "Writable" else stringResource(R.string.ui_restricted),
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
                text = stringResource(R.string.ui_what_root_shizuku_unlock),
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
            title = stringResource(R.string.ui_smart_storage_manager),
            subtitle = stringResource(R.string.ui_per_console_local_rom_footprint_offload_rom_deletes),
        )
    }
    if (storageBreakdown.isEmpty()) {
        item(key = "smart_storage_empty") {
            Text(
                text = stringResource(R.string.ui_no_locally_installed_roms_detected),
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
                        text = stringResource(R.string.ui_installed_2, entry.installedCount, sizeLabel),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ConsoleOutlinedButton(onClick = { onOffloadSystem(entry.canonicalSlug) }) {
                    Text(stringResource(R.string.ui_offload_rom))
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
            title = stringResource(R.string.settings_category_emulators),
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
                Text(stringResource(R.string.ui_gpu_driver_manager))
            }
            Text(
                text = stringResource(R.string.ui_adrenotools_turnip_vulkan_drivers_emulator),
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
                    cornerRadius = 12.dp,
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
                        text = stringResource(R.string.ui_installed_3, installedCount, group.emulators.size),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (installedCount > 0) installedAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription =
                            if (expanded) {
                                stringResource(
                                    R.string.ui_collapse,
                                    group.category.title,
                                )
                            } else {
                                stringResource(R.string.ui_expand, group.category.title)
                            },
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
                    cornerRadius = 12.dp,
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
                    text = stringResource(if (item.isInstalled) R.string.ui_installed else R.string.ui_not_installed),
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
            title = stringResource(R.string.settings_category_appearance),
            subtitle = stringResource(R.string.ui_customize_theme_colors_game_tile_badges_background_blur),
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
            label = stringResource(R.string.ui_show_system_icon_on_game_tiles),
            checked = prefs.showSystemBadgeOnTiles,
            focusRequester = if (themes.isEmpty()) firstControlFocus else null,
            onCheckedChange = { v -> actions.onUpdatePrefs { it.copy(showSystemBadgeOnTiles = v) } },
        )
    }
    item(key = "app_quick_console_media_strip") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_show_audio_strip_in_menu),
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
        ConsoleToggleRow(stringResource(R.string.ui_haptic_feedback), prefs.hapticsEnabled) { v ->
            actions.onUpdatePrefs { it.copy(hapticsEnabled = v) }
        }
    }
    item(key = "app_sfx") {
        ConsoleToggleRow(stringResource(R.string.ui_ui_sound_effects), prefs.sfxEnabled) { v ->
            actions.onUpdatePrefs { it.copy(sfxEnabled = v) }
        }
    }
    item(key = "app_bgm") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_ambient_console_bgm),
            subtitle = stringResource(R.string.ui_plays_looping_theme_music_from_custom_theme_packs),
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
            text = stringResource(R.string.ui_system_icon_pack),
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
            text = stringResource(R.string.ui_library_layout),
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
            title = stringResource(R.string.settings_category_system),
            subtitle = stringResource(R.string.ui_configure_controller_layout_startup_tab_default_launcher_role),
        )
    }
    item(key = "sys_ab_swap") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_swap_a_b_buttons_nintendo_layout),
            checked = prefs.swapNintendoButtons,
            focusRequester = firstControlFocus,
            onCheckedChange = { v -> actions.onUpdatePrefs { it.copy(swapNintendoButtons = v) } },
        )
    }
    streamingOnlyModeSettingsItem()
    item(key = "sys_startup_label") {
        Text(
            text = stringResource(R.string.ui_default_startup_tab),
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
            ConsoleTonalButton(
                onClick = actions.onRequestHomeRole,
            ) { Text(stringResource(R.string.ui_set_as_default_home, BrandConfig.appName)) }
            ConsoleButton(onClick = actions.onOpenDeviceSettings) { Text(stringResource(R.string.ui_open_android_device_settings)) }
        }
    }
    oemSecurityAndFleetItems(prefs = prefs, actions = actions)
    item(key = "sys_version") {
        Text(
            text = stringResource(R.string.ui_v_build, BrandConfig.appName, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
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
            label = stringResource(R.string.ui_floating_bottom_dock),
            subtitle = stringResource(R.string.ui_shows_the_touch_only_settings_apps_menu_audio),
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
                text = stringResource(R.string.ui_navigation_dock_edge_swipes_removed),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text =
                    stringResource(R.string.ui_replaced_across_handhelds_and_tablets_by_the_floating),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    item(key = "sys_hide_control_hints") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_hide_bottom_control_hints_when_gamepad_connected),
            subtitle = stringResource(R.string.ui_hides_the_bottom_button_bar_automatically_while_a),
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
                text = stringResource(R.string.ui_streaming_only_mode),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.ui_auto_hides_empty_romm_emulator_tabs_and),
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
