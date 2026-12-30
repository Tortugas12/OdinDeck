package dev.odindeck.launcher.ui.onboarding

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleSelectableButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.resolveHintButtonLabel
import dev.odindeck.launcher.ui.theme.LocalOdinSemanticColors

enum class OnboardingStep(
    val stepIndex: Int,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    val title: String,
    val subtitle: String,
) {
    WELCOME_CONTROLS(
        stepIndex = 0,
        titleRes = R.string.onboarding_step_welcome_title,
        subtitleRes = R.string.onboarding_step_welcome_subtitle,
        title = "Welcome & Controller Layout",
        subtitle = "Choose your face-button style and test Confirm / Back feel right away.",
    ),
    LOOK_AND_FEEL(
        stepIndex = 1,
        titleRes = R.string.onboarding_step_look_title,
        subtitleRes = R.string.onboarding_step_look_subtitle,
        title = "Look & Feel",
        subtitle = "Pick a console theme and library density. You can fine-tune this anytime in Settings.",
    ),
    DEFAULT_HOME(
        stepIndex = 2,
        titleRes = R.string.onboarding_step_home_title,
        subtitleRes = R.string.onboarding_step_home_subtitle,
        title = "Default Home Screen",
        subtitle = "Set ${BrandConfig.appName} as your Android Home launcher for a true boot-to-console experience.",
    ),
    STORAGE_AND_EMULATORS(
        stepIndex = 3,
        titleRes = R.string.onboarding_step_storage_title,
        subtitleRes = R.string.onboarding_step_storage_subtitle,
        title = "Game & BIOS Storage",
        subtitle = "Point to your ROM and BIOS folders. Local ROMs and installed emulators are detected automatically.",
    ),
    CONNECTED_SERVICES(
        stepIndex = 4,
        titleRes = R.string.onboarding_step_services_title,
        subtitleRes = R.string.onboarding_step_services_subtitle,
        title = "Connected Services (Optional)",
        subtitle = "Pair RomM, Jellyfin + Seerr, or Playnite PC Streaming whenever you're ready.",
    ),
    CONTROLS_TOUR(
        stepIndex = 5,
        titleRes = R.string.onboarding_step_tour_title,
        subtitleRes = R.string.onboarding_step_tour_subtitle,
        title = "Quick Controls Tour",
        subtitle = "Master the handheld shortcuts and jump straight into your library.",
    ),
}

object OnboardingFlowReducer {
    val steps: List<OnboardingStep> = OnboardingStep.entries

    fun nextStep(current: OnboardingStep): OnboardingStep {
        val nextIdx = (current.stepIndex + 1).coerceAtMost(steps.lastIndex)
        return steps[nextIdx]
    }

    fun previousStep(current: OnboardingStep): OnboardingStep {
        val prevIdx = (current.stepIndex - 1).coerceAtLeast(0)
        return steps[prevIdx]
    }

    fun canGoBack(current: OnboardingStep): Boolean = current.stepIndex > 0

    fun isFinalStep(current: OnboardingStep): Boolean = current.stepIndex == steps.lastIndex

    fun progressFraction(current: OnboardingStep): Float = (current.stepIndex + 1).toFloat() / steps.size.toFloat()
}

@Composable
internal fun OnboardingWelcomeStep(
    swapNintendoButtons: Boolean,
    onSetSwapNintendo: (Boolean) -> Unit,
    firstFocus: FocusRequester,
) {
    val defaultHint = stringResource(R.string.onboarding_step_welcome_test_hint)
    var testResult by remember(defaultHint) { mutableStateOf(defaultHint) }
    val confirmGlyph = resolveHintButtonLabel("CONFIRM", swapNintendoButtons)
    val backGlyph = resolveHintButtonLabel("BACK", swapNintendoButtons)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ConsoleSelectableButton(
                selected = !swapNintendoButtons,
                onClick = {
                    onSetSwapNintendo(false)
                    testResult = "Xbox / Standard layout active: A confirms, B goes back."
                },
                focusRequester = firstFocus,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.ui_xbox_style_a_confirm_b_back), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            ConsoleSelectableButton(
                selected = swapNintendoButtons,
                onClick = {
                    onSetSwapNintendo(true)
                    testResult = "Nintendo layout active: B confirms, A goes back."
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.ui_nintendo_style_b_confirm_a_back), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Gamepad,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.ui_live_button_test_confirm_back, confirmGlyph, backGlyph),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = testResult,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ConsoleOutlinedButton(
                    onClick = { testResult = "Confirmed with $confirmGlyph! Navigation haptics & SFX are ready." },
                ) {
                    Text(stringResource(R.string.ui_test, confirmGlyph))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OnboardingLookAndFeelStep(
    prefs: LauncherPreferences,
    availableThemes: List<ThemePack>,
    onSelectTheme: (ThemePack) -> Unit,
    onUpdatePrefs: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
    firstFocus: FocusRequester,
) {
    val featuredThemes = remember(availableThemes) { availableThemes.take(6) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.ui_console_theme), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            featuredThemes.forEachIndexed { idx, theme ->
                ConsoleSelectableButton(
                    selected = prefs.activeThemeId == theme.id,
                    onClick = { onSelectTheme(theme) },
                    focusRequester = if (idx == 0) firstFocus else null,
                ) {
                    Text(theme.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Text(stringResource(R.string.ui_library_density), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(4 to "Large (4 cols)", 6 to "Balanced (6 cols)", 8 to "Compact (8 cols)").forEach { (cols, label) ->
                ConsoleSelectableButton(
                    selected = prefs.gridColumns == cols,
                    onClick = { onUpdatePrefs { it.copy(gridColumns = cols) } },
                ) {
                    Text(label)
                }
            }
        }
    }
}

@Composable
internal fun OnboardingDefaultHomeStep(
    isDefaultHome: Boolean,
    onRequestHomeRole: () -> Unit,
    firstFocus: FocusRequester,
) {
    val doneColor = LocalOdinSemanticColors.current.statusCompleted
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border =
            BorderStroke(
                width = 1.dp,
                color = if (isDefaultHome) doneColor.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant,
            ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isDefaultHome) Icons.Rounded.CheckCircle else Icons.Rounded.Home,
                contentDescription = null,
                tint = if (isDefaultHome) doneColor else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text =
                        if (isDefaultHome) {
                            stringResource(
                                R.string.ui_is_your_default_home,
                                BrandConfig.appName,
                            )
                        } else {
                            stringResource(R.string.ui_set_as_default_home_app)
                        },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text =
                        if (isDefaultHome) {
                            stringResource(R.string.ui_pressing_the_home_button_will_always_return_cleanly)
                        } else {
                            stringResource(R.string.ui_recommended_for_dedicated_handhelds_you_can_still_open)
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ConsoleTonalButton(
                onClick = onRequestHomeRole,
                focusRequester = firstFocus,
            ) {
                Text(stringResource(if (isDefaultHome) R.string.ui_verified else R.string.ui_set_home))
            }
        }
    }
}

@Composable
internal fun OnboardingStorageStep(
    detectedEmulatorCount: Int,
    checklist: OnboardingChecklistStatus,
    onPickRomFolder: () -> Unit,
    onPickBiosFolder: () -> Unit,
    onScanLocalRoms: () -> Unit,
    firstFocus: FocusRequester,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.ui_supported_emulators_detected_on_this_device, detectedEmulatorCount),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
        )
        OnboardingActionCard(
            icon = Icons.Rounded.Folder,
            title = stringResource(R.string.ui_roms_folder),
            subtitle =
                if (checklist.hasRomFolder) {
                    checklist.selectedRomFolder.ifBlank { "ROM folder selected" }
                } else {
                    "Pick your root ROMs folder (subfolders per console)"
                },
            completed = checklist.hasRomFolder,
            actionLabel = stringResource(if (checklist.hasRomFolder) R.string.ui_change else R.string.ui_pick),
            focusRequester = firstFocus,
            onClick = onPickRomFolder,
        )
        OnboardingActionCard(
            icon = Icons.Rounded.Folder,
            title = stringResource(R.string.ui_bios_folder_optional),
            subtitle =
                if (checklist.hasBiosFolder) {
                    checklist.selectedBiosFolder.ifBlank { "BIOS folder selected" }
                } else {
                    "Pick your BIOS folder for PS1, PS2, Dreamcast & Saturn"
                },
            completed = checklist.hasBiosFolder,
            actionLabel = stringResource(if (checklist.hasBiosFolder) R.string.ui_change else R.string.ui_pick),
            onClick = onPickBiosFolder,
        )
        val scanLabel =
            when {
                checklist.isScanningLocalRoms -> "Scanning local ROMs…"
                checklist.localGamesCount > 0 -> "Rescan ROMs (${checklist.localGamesCount} installed)"
                else -> "Scan Local ROMs Now"
            }
        ConsoleTonalButton(
            onClick = onScanLocalRoms,
            enabled = checklist.canScanLocalRoms,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(scanLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun OnboardingServicesStep(
    checklist: OnboardingChecklistStatus,
    onOpenSettingsSection: (String) -> Unit,
    firstFocus: FocusRequester,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OnboardingActionCard(
            icon = Icons.Rounded.Cloud,
            title = stringResource(R.string.ui_romm_game_server),
            subtitle = checklist.serverSummary.ifBlank { "Cloud ROM library, saves, BIOS & Redump Importer" },
            completed = checklist.isServerPaired,
            actionLabel = stringResource(R.string.ui_configure),
            focusRequester = firstFocus,
            onClick = { onOpenSettingsSection(ConsoleNavState.SECTION_ROMM) },
        )
        OnboardingActionCard(
            icon = Icons.Rounded.Movie,
            title = stringResource(R.string.ui_jellyfin_media_seerr),
            subtitle = stringResource(R.string.ui_stream_movies_tv_shows_offline_downloads_media_requests),
            completed = checklist.isJellyfinPaired,
            actionLabel = stringResource(R.string.ui_configure),
            onClick = { onOpenSettingsSection(ConsoleNavState.SECTION_JELLYFIN) },
        )
        OnboardingActionCard(
            icon = Icons.Rounded.Computer,
            title = stringResource(R.string.ui_playnite_pc_streaming),
            subtitle = stringResource(R.string.ui_apollo_artemis_moonlight_pc_game_streaming_wake_on),
            completed = checklist.isPcPaired,
            actionLabel = stringResource(R.string.ui_configure),
            onClick = { onOpenSettingsSection(ConsoleNavState.SECTION_PC_STREAMING) },
        )
    }
}

@Composable
internal fun OnboardingControlsTourStep(
    swapNintendoButtons: Boolean,
    firstFocus: FocusRequester,
) {
    val confirm = resolveHintButtonLabel("CONFIRM", swapNintendoButtons)
    val back = resolveHintButtonLabel("BACK", swapNintendoButtons)
    val shortcuts =
        listOf(
            "L1 / R1" to "Switch main tabs (Home, Systems, All Games, Videos, Discover, Downloads)",
            "L2 / R2" to "Switch sub-tabs inside Videos, Discover, and Downloads",
            "X" to "Quick Actions menu on any game, system, or app tile",
            "Y" to "Search, sort, and filter the list you are browsing",
            "L1 + R1" to "Global Search across games, systems, movies, and shows",
            "Start / Select" to "Open Menu drawer or Settings drawer",
            "$confirm / $back" to "Confirm selection or navigate back",
        )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shortcuts.forEachIndexed { idx, (keys, desc) ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = keys,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        ConsoleOutlinedButton(
            onClick = {},
            focusRequester = firstFocus,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.ui_all_set_press_start_playing_below_to_enter, BrandConfig.appName))
        }
    }
}

@Composable
private fun OnboardingActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    completed: Boolean,
    actionLabel: String,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    val doneColor = LocalOdinSemanticColors.current.statusCompleted
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border =
            BorderStroke(
                width = 1.dp,
                color = if (completed) doneColor.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
            ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (completed) Icons.Rounded.CheckCircle else icon,
                contentDescription = null,
                tint = if (completed) doneColor else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ConsoleTonalButton(onClick = onClick, focusRequester = focusRequester) {
                Text(actionLabel)
            }
        }
    }
}
