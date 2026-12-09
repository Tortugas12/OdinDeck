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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing

private val ChecklistDoneColor = Color(0xFF34D399)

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
        modifier = modifier.fillMaxSize().padding(horizontal = if (isCompactPortrait) 12.dp else 24.dp, vertical = 14.dp),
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${checklist.completedStepsCount}/3 steps ready",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ConsoleButton(
                        onClick = onFinish,
                        focusRequester = enterFocus,
                    ) {
                        Text("Enter ${BrandConfig.appName}")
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
            text = "Welcome to ${BrandConfig.appName}",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
        )
        Text(
            text = "Set up your handheld or phone with least-privilege SAF folder access — no All Files permission required.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "• Auto-detected $detectedEmulatorCount installed emulators.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        OnboardingChecklistRow(
            title = "1. Set Default Home",
            subtitle = if (checklist.isDefaultHome) "Default Home active" else "Tap to set as launcher",
            completed = checklist.isDefaultHome,
            actionLabel = if (checklist.isDefaultHome) "Done" else "Set",
            onClick = onRequestHomeRole,
        )
        OnboardingChecklistRow(
            title = "2. Base ROM Folder",
            subtitle =
                if (checklist.hasRomFolder) {
                    checklist.selectedRomFolder.ifBlank { "SAF folder selected" }
                } else {
                    "Pick SAF folder (no All Files permission)"
                },
            completed = checklist.hasRomFolder,
            actionLabel = if (checklist.hasRomFolder) "Change" else "Pick",
            onClick = onPickRomFolder,
        )
        OnboardingChecklistRow(
            title = "3. Pair RomM / PC",
            subtitle =
                if (checklist.isServerPaired) {
                    checklist.serverSummary.ifBlank { "RomM / PC connected" }
                } else {
                    "Optional — pair in Settings"
                },
            completed = checklist.isServerPaired,
            actionLabel = if (checklist.isServerPaired) "Done" else "Pair",
            onClick = onOpenSettings,
        )
        val scanLabel =
            when {
                checklist.isScanningLocalRoms -> "Scanning Local ROMs..."
                checklist.localGamesCount > 0 -> "Scan Local ROMs Now (${checklist.localGamesCount} found)"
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
private fun OnboardingChecklistRow(
    title: String,
    subtitle: String,
    completed: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border =
            BorderStroke(
                width = 1.dp,
                color = if (completed) ChecklistDoneColor.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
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
                contentDescription = if (completed) "Completed" else "Pending",
                tint = if (completed) ChecklistDoneColor else MaterialTheme.colorScheme.onSurfaceVariant,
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
                color = if (completed) ChecklistDoneColor else MaterialTheme.colorScheme.primary,
            )
        }
    }
}
