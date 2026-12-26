@file:Suppress("MatchingDeclarationName")

package dev.odindeck.launcher.ui.onboarding

import android.app.role.RoleManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.theme.LocalOdinSemanticColors

@Immutable
data class OnboardingChecklistStatus(
    val isDefaultHome: Boolean = false,
    val hasRomFolder: Boolean = false,
    val selectedRomFolder: String = "",
    val isServerPaired: Boolean = false,
    val serverSummary: String = "",
    val isScanningLocalRoms: Boolean = false,
    val localGamesCount: Int = 0,
) {
    val completedStepsCount: Int
        get() = listOf(isDefaultHome, hasRomFolder, isServerPaired).count { it }

    val canScanLocalRoms: Boolean
        get() = hasRomFolder && !isScanningLocalRoms
}

internal fun isDefaultHomeRoleHeld(context: Context): Boolean =
    runCatching {
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true
    }.getOrDefault(false)

@Composable
fun OnboardingWizard(
    detectedEmulatorCount: Int,
    checklist: OnboardingChecklistStatus = OnboardingChecklistStatus(),
    onRequestHomeRole: () -> Unit,
    onPickRomFolder: () -> Unit,
    onOpenSettings: () -> Unit,
    onScanLocalRoms: () -> Unit = {},
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val enterFocus = remember { FocusRequester() }
    val isCompactPortrait = rememberIsCompactPortrait()
    RequestInitialFocus(focusRequester = enterFocus, key = "onboarding_enter")

    val containerModifier =
        if (isCompactPortrait) {
            Modifier
                .fillMaxWidth(0.94f)
                .wrapContentHeight()
                .heightIn(max = 680.dp)
        } else {
            Modifier
                .fillMaxWidth(0.86f)
                .widthIn(max = 760.dp)
                .wrapContentHeight()
                .heightIn(max = 460.dp)
        }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .displayCutoutPadding()
                .imePadding()
                .padding(horizontal = if (isCompactPortrait) 12.dp else 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = containerModifier,
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(if (isCompactPortrait) 18.dp else 22.dp)) {
                OnboardingChecklistBody(
                    detectedEmulatorCount = detectedEmulatorCount,
                    checklist = checklist,
                    onRequestHomeRole = onRequestHomeRole,
                    onPickRomFolder = onPickRomFolder,
                    onOpenSettings = onOpenSettings,
                    onScanLocalRoms = onScanLocalRoms,
                    modifier = Modifier.weight(1f, fill = false),
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_steps_ready, checklist.completedStepsCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val swapNintendo = dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons.current
                        val confirmGlyph =
                            dev.odindeck.launcher.ui.components
                                .resolveHintButtonLabel("CONFIRM", swapNintendo)
                        val backGlyph =
                            dev.odindeck.launcher.ui.components
                                .resolveHintButtonLabel("BACK", swapNintendo)
                        Text(
                            text = "D-pad to move · $confirmGlyph to select · $backGlyph to skip",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    ConsoleButton(
                        onClick = onFinish,
                        focusRequester = enterFocus,
                    ) {
                        Text(stringResource(R.string.onboarding_enter_app, BrandConfig.appName))
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingChecklistBody(
    detectedEmulatorCount: Int,
    checklist: OnboardingChecklistStatus,
    onRequestHomeRole: () -> Unit,
    onPickRomFolder: () -> Unit,
    onOpenSettings: () -> Unit,
    onScanLocalRoms: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.onboarding_welcome_title, BrandConfig.appName),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
        )
        Text(
            text = stringResource(R.string.onboarding_welcome_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.onboarding_emulators_detected, detectedEmulatorCount),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        OnboardingChecklistRow(
            title = stringResource(R.string.onboarding_step1_title),
            subtitle =
                if (checklist.isDefaultHome) {
                    stringResource(R.string.onboarding_step1_done_subtitle)
                } else {
                    stringResource(R.string.onboarding_step1_todo_subtitle)
                },
            completed = checklist.isDefaultHome,
            actionLabel =
                if (checklist.isDefaultHome) {
                    stringResource(R.string.onboarding_action_done)
                } else {
                    stringResource(R.string.onboarding_action_set)
                },
            onClick = onRequestHomeRole,
        )
        OnboardingChecklistRow(
            title = stringResource(R.string.onboarding_step2_title),
            subtitle =
                if (checklist.hasRomFolder) {
                    checklist.selectedRomFolder.ifBlank { stringResource(R.string.onboarding_step2_done_fallback) }
                } else {
                    stringResource(R.string.onboarding_step2_todo_subtitle)
                },
            completed = checklist.hasRomFolder,
            actionLabel =
                if (checklist.hasRomFolder) {
                    stringResource(R.string.onboarding_action_change)
                } else {
                    stringResource(R.string.onboarding_action_pick)
                },
            onClick = onPickRomFolder,
        )
        OnboardingChecklistRow(
            title = stringResource(R.string.onboarding_step3_title),
            subtitle =
                if (checklist.isServerPaired) {
                    checklist.serverSummary.ifBlank { stringResource(R.string.onboarding_step3_done_fallback) }
                } else {
                    stringResource(R.string.onboarding_step3_todo_subtitle)
                },
            completed = checklist.isServerPaired,
            actionLabel =
                if (checklist.isServerPaired) {
                    stringResource(R.string.onboarding_action_done)
                } else {
                    stringResource(R.string.onboarding_action_connect)
                },
            onClick = onOpenSettings,
        )
        val scanLabel =
            when {
                checklist.isScanningLocalRoms -> stringResource(R.string.onboarding_scan_running)
                checklist.localGamesCount > 0 ->
                    stringResource(R.string.onboarding_scan_with_count, checklist.localGamesCount)
                else -> stringResource(R.string.onboarding_scan_idle)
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
private fun OnboardingChecklistRow(
    title: String,
    subtitle: String,
    completed: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val doneColor = LocalOdinSemanticColors.current.statusCompleted
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border =
            BorderStroke(
                width = 1.dp,
                color = if (completed) doneColor.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
            ),
        modifier =
            Modifier
                .fillMaxWidth()
                .consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = 14.dp,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ).consoleClickable(interactionSource = interactionSource, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (completed) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription =
                    if (completed) {
                        stringResource(R.string.onboarding_status_completed)
                    } else {
                        stringResource(R.string.onboarding_status_pending)
                    },
                tint = if (completed) doneColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (completed) doneColor else MaterialTheme.colorScheme.primary,
            )
        }
    }
}
