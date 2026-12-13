package dev.odindeck.launcher.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleGlassOverlayCard
import dev.odindeck.launcher.ui.components.ConsoleGlassTokens
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import java.util.Locale

private const val SETTINGS_COMPACT_BREAKPOINT_DP = 600

@Composable
internal fun BoxScope.SettingsDrawerOverlay(
    visible: Boolean,
    selectedCategory: SettingsCategory?,
    rememberData: @Composable () -> SettingsScreenData,
    rememberActions: @Composable () -> SettingsActions,
    onSelectCategory: (SettingsCategory) -> Unit,
    onCollapseSubmenu: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isActiveDrawer: Boolean = visible,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(tween(260)) { -it } + fadeIn(tween(200)),
        exit = slideOutHorizontally(tween(200)) { -it } + fadeOut(tween(160)),
        modifier =
            modifier
                .align(Alignment.CenterStart)
                .padding(start = 16.dp, top = 64.dp, bottom = 18.dp, end = 16.dp)
                .fillMaxHeight(),
    ) {
        val data = rememberData()
        val actions = rememberActions()
        val isCompact = LocalConfiguration.current.screenWidthDp < SETTINGS_COMPACT_BREAKPOINT_DP
        val forms = rememberSettingsFormStates(data)
        val railFocusRequesters = remember { SettingsCategory.entries.associateWith { FocusRequester() } }
        val railFirstFocus = railFocusRequesters.getValue(SettingsCategory.entries.first())
        val inputModeManager = LocalInputModeManager.current
        var lastSelectedCategory by remember { mutableStateOf<SettingsCategory?>(null) }
        var activeEditingFieldKey by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(visible, isActiveDrawer, selectedCategory) {
            if (!visible || !isActiveDrawer) return@LaunchedEffect
            if (selectedCategory != null) {
                lastSelectedCategory = selectedCategory
            } else {
                val target = lastSelectedCategory?.let { railFocusRequesters[it] } ?: railFirstFocus
                acquireFocusWithRetry(target, inputModeManager)
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .fillMaxHeight()
                    .focusGroup()
                    .focusProperties {
                        onExit = { if (isActiveDrawer) cancelFocusChange() }
                    },
        ) {
            if (!isCompact || selectedCategory == null) {
                SettingsDrawerRailCard(
                    selectedCategory = selectedCategory,
                    isActiveDrawer = isActiveDrawer,
                    data = data,
                    railFocusRequesters = railFocusRequesters,
                    isCompact = isCompact,
                    onSelectCategory = onSelectCategory,
                    onDismiss = onDismiss,
                )
            }
            AnimatedVisibility(
                visible = selectedCategory != null,
                enter = slideInHorizontally(tween(220)) { -it / 2 } + fadeIn(tween(180)),
                exit = slideOutHorizontally(tween(180)) { -it / 2 } + fadeOut(tween(140)),
            ) {
                selectedCategory?.let { category ->
                    SettingsDrawerSubmenuCard(
                        category = category,
                        isActiveDrawer = isActiveDrawer,
                        data = data,
                        forms = forms,
                        activeEditingFieldKey = activeEditingFieldKey,
                        onRequestTextEdit = { activeEditingFieldKey = it },
                        actions = actions,
                        isCompact = isCompact,
                        onCollapseSubmenu = onCollapseSubmenu,
                        onDismiss = onDismiss,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsDrawerRailCard(
    selectedCategory: SettingsCategory?,
    isActiveDrawer: Boolean,
    data: SettingsScreenData,
    railFocusRequesters: Map<SettingsCategory, FocusRequester>,
    isCompact: Boolean,
    onSelectCategory: (SettingsCategory) -> Unit,
    onDismiss: () -> Unit,
) {
    val railEntries = remember { buildGroupedRailItems(SettingsCategory.entries) }
    val widthModifier = if (isCompact) Modifier.fillMaxWidth(0.92f) else Modifier.width(270.dp)
    ConsoleGlassOverlayCard(
        contentPadding = PaddingValues(0.dp),
        modifier =
            widthModifier
                .fillMaxHeight()
                .pointerInput(Unit) { detectTapGestures { } }
                .focusProperties { canFocus = isActiveDrawer && selectedCategory == null },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Settings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Close Settings", modifier = Modifier.size(18.dp))
            }
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
        LazyColumn(
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(railEntries, key = { it.key }) { entry ->
                when (entry) {
                    is SettingsRailEntry.Header -> {
                        Text(
                            text = entry.group.title.uppercase(Locale.US),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = ConsoleGlassTokens.CyanAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 2.dp),
                        )
                    }
                    is SettingsRailEntry.Category -> {
                        val cat = entry.category
                        val dotActive = resolveRailStatusDot(cat, data)
                        SettingsDrawerRailItem(
                            category = cat,
                            selected = cat == selectedCategory,
                            statusDotActive = dotActive,
                            modifier = Modifier.focusRequester(railFocusRequesters.getValue(cat)),
                            onClick = { onSelectCategory(cat) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsDrawerRailItem(
    category: SettingsCategory,
    selected: Boolean,
    statusDotActive: Boolean?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val bg =
        when {
            selected -> ConsoleGlassTokens.SelectedPillSurfaceColor
            focused -> ConsoleGlassTokens.CyanAccent.copy(alpha = 0.16f)
            else -> Color.White.copy(alpha = 0.04f)
        }
    val border =
        when {
            focused -> BorderStroke(1.5.dp, ConsoleGlassTokens.CyanAccent)
            selected -> BorderStroke(1.dp, ConsoleGlassTokens.CyanAccent.copy(alpha = 0.65f))
            else -> BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
        }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = border,
        modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                tint = if (selected || focused) ConsoleGlassTokens.CyanAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = category.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (statusDotActive != null) {
                Box(
                    modifier =
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (statusDotActive) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.25f)),
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun SettingsDrawerSubmenuCard(
    category: SettingsCategory,
    isActiveDrawer: Boolean,
    data: SettingsScreenData,
    forms: SettingsFormStates,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    actions: SettingsActions,
    isCompact: Boolean,
    onCollapseSubmenu: () -> Unit,
    onDismiss: () -> Unit,
) {
    val detailFirstFocus = remember(category) { FocusRequester() }
    val backButtonFocus = remember(category) { FocusRequester() }
    val inputModeManager = LocalInputModeManager.current
    LaunchedEffect(category, isActiveDrawer) {
        if (!isActiveDrawer) return@LaunchedEffect
        val acquired = acquireFocusWithRetry(detailFirstFocus, inputModeManager)
        if (!acquired) {
            acquireFocusWithRetry(backButtonFocus, inputModeManager)
        }
    }
    val widthModifier =
        if (isCompact) {
            Modifier.fillMaxWidth(0.92f)
        } else {
            Modifier.widthIn(min = 380.dp, max = 560.dp).fillMaxWidth()
        }
    ConsoleGlassOverlayCard(
        contentPadding = PaddingValues(0.dp),
        modifier =
            widthModifier
                .fillMaxHeight()
                .pointerInput(Unit) { detectTapGestures { } }
                .focusGroup()
                .focusProperties {
                    onExit = { if (isActiveDrawer) cancelFocusChange() }
                },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(
                onClick = onCollapseSubmenu,
                modifier = Modifier.size(32.dp).focusRequester(backButtonFocus),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Settings categories")
            }
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                tint = ConsoleGlassTokens.CyanAccent,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = category.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Close Settings", modifier = Modifier.size(18.dp))
            }
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
        Spacer(Modifier.height(4.dp))
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            settingsDetailItems(
                selectedCategory = category,
                data = data,
                forms = forms,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestTextEdit,
                detailFirstFocus = detailFirstFocus,
                actions = actions,
            )
        }
    }
}
