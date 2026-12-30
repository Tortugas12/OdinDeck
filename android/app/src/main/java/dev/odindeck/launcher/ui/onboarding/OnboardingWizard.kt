@file:Suppress("MatchingDeclarationName")

package dev.odindeck.launcher.ui.onboarding

import android.app.role.RoleManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTextButton
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.input.RequestInitialFocus

@Immutable
data class OnboardingChecklistStatus(
    val isDefaultHome: Boolean = false,
    val hasRomFolder: Boolean = false,
    val selectedRomFolder: String = "",
    val hasBiosFolder: Boolean = false,
    val selectedBiosFolder: String = "",
    val isServerPaired: Boolean = false,
    val serverSummary: String = "",
    val isJellyfinPaired: Boolean = false,
    val isPcPaired: Boolean = false,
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
    prefs: LauncherPreferences = LauncherPreferences(),
    availableThemes: List<ThemePack> = emptyList(),
    onSelectTheme: (ThemePack) -> Unit = {},
    onUpdatePrefs: ((LauncherPreferences) -> LauncherPreferences) -> Unit = {},
    onPickBiosFolder: () -> Unit = {},
    onOpenSettingsSection: (String) -> Unit = { _ -> onOpenSettings() },
) {
    var currentStep by rememberSaveable { mutableStateOf(OnboardingStep.WELCOME_CONTROLS) }
    val stepFocus = remember(currentStep) { FocusRequester() }
    val isCompactPortrait = rememberIsCompactPortrait()
    RequestInitialFocus(focusRequester = stepFocus, key = "onboarding_step_${currentStep.name}")

    val containerModifier =
        if (isCompactPortrait) {
            Modifier.fillMaxWidth(0.94f).wrapContentHeight().heightIn(max = 680.dp)
        } else {
            Modifier
                .fillMaxWidth(0.88f)
                .widthIn(max = 820.dp)
                .wrapContentHeight()
                .heightIn(max = 520.dp)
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
                OnboardingStepHeader(currentStep = currentStep)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 10.dp))
                AnimatedContent(
                    targetState = currentStep,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "onboarding_step_content",
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                ) { step ->
                    OnboardingStepBody(
                        step = step,
                        detectedEmulatorCount = detectedEmulatorCount,
                        checklist = checklist,
                        prefs = prefs,
                        availableThemes = availableThemes,
                        stepFocus = stepFocus,
                        onSelectTheme = onSelectTheme,
                        onUpdatePrefs = onUpdatePrefs,
                        onRequestHomeRole = onRequestHomeRole,
                        onPickRomFolder = onPickRomFolder,
                        onPickBiosFolder = onPickBiosFolder,
                        onScanLocalRoms = onScanLocalRoms,
                        onOpenSettingsSection = onOpenSettingsSection,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 10.dp))
                OnboardingFooterBar(
                    currentStep = currentStep,
                    onBack = { currentStep = OnboardingFlowReducer.previousStep(currentStep) },
                    onSkip = onFinish,
                    onNext = {
                        if (OnboardingFlowReducer.isFinalStep(currentStep)) {
                            onFinish()
                        } else {
                            currentStep = OnboardingFlowReducer.nextStep(currentStep)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun OnboardingStepHeader(currentStep: OnboardingStep) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.ui_setup, BrandConfig.appName),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.ui_step_of, currentStep.stepIndex + 1, OnboardingFlowReducer.steps.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val progressColor =
            if (OnboardingFlowReducer.isFinalStep(currentStep)) {
                dev.odindeck.launcher.ui.theme.LocalOdinSemanticColors.current.statusCompleted
            } else {
                MaterialTheme.colorScheme.primary
            }
        LinearProgressIndicator(
            progress = { OnboardingFlowReducer.progressFraction(currentStep) },
            color = progressColor,
            modifier = Modifier.fillMaxWidth().height(5.dp),
        )
        val subtitleText =
            if (currentStep == OnboardingStep.DEFAULT_HOME) {
                stringResource(currentStep.subtitleRes, BrandConfig.appName)
            } else {
                stringResource(currentStep.subtitleRes)
            }
        Text(
            text = stringResource(currentStep.titleRes),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitleText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
@Suppress("LongParameterList")
private fun OnboardingStepBody(
    step: OnboardingStep,
    detectedEmulatorCount: Int,
    checklist: OnboardingChecklistStatus,
    prefs: LauncherPreferences,
    availableThemes: List<ThemePack>,
    stepFocus: FocusRequester,
    onSelectTheme: (ThemePack) -> Unit,
    onUpdatePrefs: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
    onRequestHomeRole: () -> Unit,
    onPickRomFolder: () -> Unit,
    onPickBiosFolder: () -> Unit,
    onScanLocalRoms: () -> Unit,
    onOpenSettingsSection: (String) -> Unit,
) {
    when (step) {
        OnboardingStep.WELCOME_CONTROLS ->
            OnboardingWelcomeStep(
                swapNintendoButtons = prefs.swapNintendoButtons,
                onSetSwapNintendo = { swap -> onUpdatePrefs { it.copy(swapNintendoButtons = swap) } },
                firstFocus = stepFocus,
            )
        OnboardingStep.LOOK_AND_FEEL ->
            OnboardingLookAndFeelStep(
                prefs = prefs,
                availableThemes = availableThemes,
                onSelectTheme = onSelectTheme,
                onUpdatePrefs = onUpdatePrefs,
                firstFocus = stepFocus,
            )
        OnboardingStep.DEFAULT_HOME ->
            OnboardingDefaultHomeStep(
                isDefaultHome = checklist.isDefaultHome,
                onRequestHomeRole = onRequestHomeRole,
                firstFocus = stepFocus,
            )
        OnboardingStep.STORAGE_AND_EMULATORS ->
            OnboardingStorageStep(
                detectedEmulatorCount = detectedEmulatorCount,
                checklist = checklist,
                onPickRomFolder = onPickRomFolder,
                onPickBiosFolder = onPickBiosFolder,
                onScanLocalRoms = onScanLocalRoms,
                firstFocus = stepFocus,
            )
        OnboardingStep.CONNECTED_SERVICES ->
            OnboardingServicesStep(
                checklist = checklist,
                onOpenSettingsSection = onOpenSettingsSection,
                firstFocus = stepFocus,
            )
        OnboardingStep.CONTROLS_TOUR ->
            OnboardingControlsTourStep(
                swapNintendoButtons = prefs.swapNintendoButtons,
                firstFocus = stepFocus,
            )
    }
}

@Composable
private fun OnboardingFooterBar(
    currentStep: OnboardingStep,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (OnboardingFlowReducer.canGoBack(currentStep)) {
                ConsoleOutlinedButton(onClick = onBack) { Text(stringResource(R.string.ui_back)) }
            }
            ConsoleTextButton(onClick = onSkip) { Text(stringResource(R.string.ui_skip_setup)) }
        }
        ConsoleButton(onClick = onNext) {
            Text(
                if (OnboardingFlowReducer.isFinalStep(
                        currentStep,
                    )
                ) {
                    stringResource(R.string.ui_start_playing)
                } else {
                    stringResource(R.string.ui_next)
                },
            )
        }
    }
}
