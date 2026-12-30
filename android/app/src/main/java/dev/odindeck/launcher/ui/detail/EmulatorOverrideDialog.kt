package dev.odindeck.launcher.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.db.EmulatorOverrideEntity
import dev.odindeck.launcher.data.emulator.ResolvedEmulator
import dev.odindeck.launcher.ui.GameEmulatorUiState
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTextButton
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons

data class RetroArchCoreOption(
    val coreId: String,
    val label: String,
)

object RetroArchCoreCatalog {
    fun coresForPlatform(platformSlug: String): List<RetroArchCoreOption> =
        when (platformSlug.lowercase()) {
            "nes", "famicom" ->
                listOf(
                    RetroArchCoreOption("mesen_libretro_android.so", "Mesen"),
                    RetroArchCoreOption("fceumm_libretro_android.so", "FCEUmm"),
                    RetroArchCoreOption("nestopia_libretro_android.so", "Nestopia UE"),
                )
            "snes", "sfc" ->
                listOf(
                    RetroArchCoreOption("snes9x_libretro_android.so", "Snes9x"),
                    RetroArchCoreOption("bsnes_libretro_android.so", "bsnes"),
                    RetroArchCoreOption("mesen-s_libretro_android.so", "Mesen-S"),
                )
            "gba" ->
                listOf(
                    RetroArchCoreOption("mgba_libretro_android.so", "mGBA"),
                    RetroArchCoreOption("gpsp_libretro_android.so", "gpSP"),
                    RetroArchCoreOption("vbam_libretro_android.so", "VBA-M"),
                )
            "gb", "gbc" ->
                listOf(
                    RetroArchCoreOption("gambatte_libretro_android.so", "Gambatte"),
                    RetroArchCoreOption("sameboy_libretro_android.so", "SameBoy"),
                    RetroArchCoreOption("mgba_libretro_android.so", "mGBA"),
                )
            "n64" ->
                listOf(
                    RetroArchCoreOption("mupen64plus_next_gles3_libretro_android.so", "Mupen64Plus-Next GLES3"),
                    RetroArchCoreOption("parallel_n64_libretro_android.so", "ParaLLEl N64"),
                )
            "psx", "ps1" ->
                listOf(
                    RetroArchCoreOption("swanstation_libretro_android.so", "SwanStation"),
                    RetroArchCoreOption("pcsx_rearmed_libretro_android.so", "PCSX ReARMed"),
                    RetroArchCoreOption("mednafen_psx_hw_libretro_android.so", "Beetle PSX HW"),
                )
            "psp" -> listOf(RetroArchCoreOption("ppsspp_libretro_android.so", "PPSSPP"))
            "nds" ->
                listOf(
                    RetroArchCoreOption("melondsds_libretro_android.so", "melonDS DS"),
                    RetroArchCoreOption("desmume_libretro_android.so", "DeSmuME"),
                )
            "genesis", "megadrive", "md", "sms", "gg", "segacd" ->
                listOf(
                    RetroArchCoreOption("genesis_plus_gx_libretro_android.so", "Genesis Plus GX"),
                    RetroArchCoreOption("picodrive_libretro_android.so", "PicoDrive"),
                )
            "saturn" ->
                listOf(
                    RetroArchCoreOption("yabasanshiro_libretro_android.so", "YabaSanshiro"),
                    RetroArchCoreOption("mednafen_saturn_libretro_android.so", "Beetle Saturn"),
                )
            "dreamcast", "dc" -> listOf(RetroArchCoreOption("flycast_libretro_android.so", "Flycast"))
            "arcade", "fbneo", "mame" ->
                listOf(
                    RetroArchCoreOption("fbneo_libretro_android.so", "FinalBurn Neo"),
                    RetroArchCoreOption("mame2003_plus_libretro_android.so", "MAME 2003-Plus"),
                )
            "pce", "tg16" -> listOf(RetroArchCoreOption("mednafen_pce_fast_libretro_android.so", "Beetle PCE Fast"))
            else -> emptyList()
        }
}

private class AdvancedEmulatorFormState(
    existing: EmulatorOverrideEntity?,
) {
    var retroArchCore by mutableStateOf(existing?.retroArchCore.orEmpty())
    var customSaveDir by mutableStateOf(existing?.customSaveDir.orEmpty())
    var customPackage by mutableStateOf(existing?.customPackageName.orEmpty())
    var customActivity by mutableStateOf(existing?.customActivityName.orEmpty())
    var customAction by mutableStateOf(existing?.customAction.orEmpty())
    var activeEditingField by mutableStateOf<String?>(null)

    fun toEntity(
        gameId: String,
        activeEmulatorId: String,
    ): EmulatorOverrideEntity =
        EmulatorOverrideEntity(
            key = "game:$gameId",
            emulatorId = activeEmulatorId,
            customPackageName = customPackage.trim().takeIf { it.isNotBlank() },
            customActivityName = customActivity.trim().takeIf { it.isNotBlank() },
            customAction = customAction.trim().takeIf { it.isNotBlank() },
            retroArchCore = retroArchCore.trim().takeIf { it.isNotBlank() },
            customSaveDir = customSaveDir.trim().takeIf { it.isNotBlank() },
            updatedAt = System.currentTimeMillis(),
        )
}

@Composable
fun EmulatorOverrideDialog(
    gameId: String,
    platformSlug: String,
    state: GameEmulatorUiState,
    onUseSystemDefault: () -> Unit,
    onSelectEmulator: (ResolvedEmulator) -> Unit,
    onSaveAdvancedOverride: (EmulatorOverrideEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val primaryFocus = rememberDialogInitialFocusRequester("emulator_picker_$gameId")
    val existing = state.activeEmulator?.override
    val suggestedCores = remember(platformSlug) { RetroArchCoreCatalog.coresForPlatform(platformSlug) }
    var showAdvanced by remember(gameId) { mutableStateOf(false) }
    val form = remember(gameId, existing) { AdvancedEmulatorFormState(existing) }

    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = { Text(stringResource(R.string.ui_emulator_core_settings), fontWeight = FontWeight.Bold) },
        text = {
            EmulatorOverrideDialogBody(
                state = state,
                primaryFocus = primaryFocus,
                suggestedCores = suggestedCores,
                showAdvanced = showAdvanced,
                onToggleAdvanced = { showAdvanced = !showAdvanced },
                form = form,
                onUseSystemDefault = onUseSystemDefault,
                onSelectEmulator = onSelectEmulator,
            )
        },
        confirmButton = {
            if (showAdvanced) {
                val activeId = state.activeEmulator?.spec?.id ?: state.defaultEmulator?.spec?.id ?: "retroarch"
                ConsoleButton(onClick = { onSaveAdvancedOverride(form.toEntity(gameId, activeId)) }) {
                    Text(stringResource(R.string.ui_save_profile))
                }
            } else {
                ConsoleTextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_close)) }
            }
        },
        dismissButton =
            if (showAdvanced) {
                { ConsoleTextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_cancel)) } }
            } else {
                null
            },
    )
}

@Composable
private fun EmulatorOverrideDialogBody(
    state: GameEmulatorUiState,
    primaryFocus: androidx.compose.ui.focus.FocusRequester,
    suggestedCores: List<RetroArchCoreOption>,
    showAdvanced: Boolean,
    onToggleAdvanced: () -> Unit,
    form: AdvancedEmulatorFormState,
    onUseSystemDefault: () -> Unit,
    onSelectEmulator: (ResolvedEmulator) -> Unit,
) {
    val defaultName = state.defaultEmulator?.spec?.displayName ?: "Auto"
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "system_default", contentType = "emulator_option") {
            EmulatorOptionRow(
                title = stringResource(R.string.ui_use_system_default),
                subtitle = "Auto ($defaultName)",
                isInstalled = state.defaultEmulator?.isInstalled == true,
                isSelected = !state.isGameOverride,
                onClick = onUseSystemDefault,
                focusRequester = primaryFocus,
            )
        }
        if (state.compatibleEmulators.isNotEmpty()) {
            item(key = "hdr_compatible", contentType = "section_header") {
                Text(
                    text = stringResource(R.string.ui_compatible_emulators),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            items(state.compatibleEmulators, key = { "compat_${it.spec.id}" }, contentType = { "emulator_option" }) { emu ->
                EmulatorOptionRow(
                    title = emu.spec.displayName,
                    subtitle = emu.installedPackage ?: "Package not found",
                    isInstalled = emu.isInstalled,
                    isSelected = state.isGameOverride && state.activeEmulator?.spec?.id == emu.spec.id,
                    onClick = { onSelectEmulator(emu) },
                )
            }
        }
        if (state.otherInstalledEmulators.isNotEmpty()) {
            item(key = "hdr_other", contentType = "section_header") {
                Text(
                    text = stringResource(R.string.ui_other_installed_emulators),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            items(state.otherInstalledEmulators, key = { "other_${it.spec.id}" }, contentType = { "emulator_option" }) { emu ->
                EmulatorOptionRow(
                    title = emu.spec.displayName,
                    subtitle = emu.installedPackage.orEmpty(),
                    isInstalled = true,
                    isSelected = state.isGameOverride && state.activeEmulator?.spec?.id == emu.spec.id,
                    onClick = { onSelectEmulator(emu) },
                )
            }
        }
        item(key = "toggle_advanced") {
            ConsoleOutlinedButton(
                onClick = onToggleAdvanced,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            ) {
                Text(
                    if (showAdvanced) {
                        stringResource(R.string.ui_hide_core_custom_profile)
                    } else {
                        stringResource(R.string.ui_retroarch_core_custom_profile)
                    },
                )
            }
        }
        if (showAdvanced) {
            item(key = "advanced_fields") {
                EmulatorAdvancedProfileFields(suggestedCores = suggestedCores, form = form)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmulatorAdvancedProfileFields(
    suggestedCores: List<RetroArchCoreOption>,
    form: AdvancedEmulatorFormState,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (suggestedCores.isNotEmpty()) {
            Text(
                text = stringResource(R.string.ui_retroarch_core),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                suggestedCores.forEach { core ->
                    if (form.retroArchCore == core.coreId) {
                        ConsoleButton(onClick = { form.retroArchCore = core.coreId }) { Text(core.label) }
                    } else {
                        ConsoleOutlinedButton(onClick = { form.retroArchCore = core.coreId }) { Text(core.label) }
                    }
                }
            }
        }
        ConsoleTextField(
            fieldKey = "emu_core",
            value = form.retroArchCore,
            onValueChange = { form.retroArchCore = it },
            label = stringResource(R.string.ui_retroarch_core_so),
            activeEditingFieldKey = form.activeEditingField,
            onRequestEdit = { form.activeEditingField = it },
        )
        ConsoleTextField(
            fieldKey = "emu_save_dir",
            value = form.customSaveDir,
            onValueChange = { form.customSaveDir = it },
            label = stringResource(R.string.ui_custom_save_directory),
            activeEditingFieldKey = form.activeEditingField,
            onRequestEdit = { form.activeEditingField = it },
        )
        ConsoleTextField(
            fieldKey = "emu_pkg",
            value = form.customPackage,
            onValueChange = { form.customPackage = it },
            label = stringResource(R.string.ui_custom_emulator_package),
            activeEditingFieldKey = form.activeEditingField,
            onRequestEdit = { form.activeEditingField = it },
        )
        ConsoleTextField(
            fieldKey = "emu_activity",
            value = form.customActivity,
            onValueChange = { form.customActivity = it },
            label = stringResource(R.string.ui_custom_activity_optional),
            activeEditingFieldKey = form.activeEditingField,
            onRequestEdit = { form.activeEditingField = it },
        )
        ConsoleTextField(
            fieldKey = "emu_action",
            value = form.customAction,
            onValueChange = { form.customAction = it },
            label = stringResource(R.string.ui_intent_action_optional),
            activeEditingFieldKey = form.activeEditingField,
            onRequestEdit = { form.activeEditingField = it },
        )
    }
}
