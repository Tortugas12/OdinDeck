package dev.odindeck.launcher.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.companion.LocalSbsStereoActive
import dev.odindeck.launcher.ui.components.ConsoleGlassOverlayCard
import dev.odindeck.launcher.ui.components.ConsoleGlassPill
import dev.odindeck.launcher.ui.components.consoleFocusGradientBrush
import dev.odindeck.launcher.ui.components.consoleSelectedBorderBrush
import dev.odindeck.launcher.ui.components.resolveDrawerStereoHorizontalPaddingDp
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.blockFocusEntry
import dev.odindeck.launcher.ui.input.scrollToTopOnFocus
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.input.topmostFocusClamp
import dev.odindeck.launcher.ui.theme.LocalOdinSemanticColors
import kotlinx.coroutines.launch
import java.util.Locale

private const val SETTINGS_COMPACT_BREAKPOINT_DP = 720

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
    isEditingText: Boolean = false,
    onEditingTextChange: (Boolean) -> Unit = {},
) {
    val horizontalPadding = resolveDrawerStereoHorizontalPaddingDp(LocalSbsStereoActive.current, 16).dp
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(tween(260)) { -it } + fadeIn(tween(200)),
        exit = slideOutHorizontally(tween(200)) { -it } + fadeOut(tween(160)),
        modifier =
            modifier
                .align(Alignment.CenterStart)
                .displayCutoutPadding()
                .imePadding()
                .padding(start = horizontalPadding, top = 64.dp, bottom = 24.dp, end = horizontalPadding)
                .fillMaxHeight(),
    ) {
        val data = rememberData()
        val actions = rememberActions()
        val isCompact = LocalConfiguration.current.screenWidthDp < SETTINGS_COMPACT_BREAKPOINT_DP
        val forms = rememberSettingsFormStates(data)
        val railEntries = remember { buildGroupedRailItems(SettingsCategory.entries) }
        val railListState = rememberLazyListState()
        val railFocusRequesters = remember { SettingsCategory.entries.associateWith { FocusRequester() } }
        val railFirstFocus = railFocusRequesters.getValue(SettingsCategory.entries.first())
        val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
        var railHasFocus by remember { mutableStateOf(false) }
        var lastSelectedCategory by remember { mutableStateOf<SettingsCategory?>(null) }
        var activeEditingFieldKey by remember { mutableStateOf<String?>(null) }
        SettingsDrawerEditSyncEffects(
            visible = visible,
            selectedCategory = selectedCategory,
            isEditingText = isEditingText,
            activeEditingFieldKey = activeEditingFieldKey,
            onClearLocalEdit = { activeEditingFieldKey = null },
            onEditingTextChange = onEditingTextChange,
        )

        SettingsRailFocusEffects(
            visible = visible,
            isActiveDrawer = isActiveDrawer,
            selectedCategory = selectedCategory,
            lastSelectedCategory = lastSelectedCategory,
            overlayRecoveryEpoch = overlayRecoveryEpoch,
            railHasFocus = railHasFocus,
            railEntries = railEntries,
            railListState = railListState,
            railFocusRequesters = railFocusRequesters,
            railFirstFocus = railFirstFocus,
            onRememberSelectedCategory = { lastSelectedCategory = it },
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .fillMaxHeight()
                    .topmostFocusClamp(isActiveDrawer),
        ) {
            if (!isCompact || selectedCategory == null) {
                SettingsDrawerRailCard(
                    railEntries = railEntries,
                    railListState = railListState,
                    selectedCategory = selectedCategory,
                    isActiveDrawer = isActiveDrawer,
                    data = data,
                    railFocusRequesters = railFocusRequesters,
                    isCompact = isCompact,
                    onRailFocusChanged = { railHasFocus = it },
                    onSelectCategory = onSelectCategory,
                    onDismiss = onDismiss,
                )
            }
            SettingsDrawerSubmenuPanel(
                selectedCategory = selectedCategory,
                isActiveDrawer = isActiveDrawer,
                data = data,
                forms = forms,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = { key ->
                    activeEditingFieldKey = key
                    onEditingTextChange(key != null)
                },
                actions = actions,
                isCompact = isCompact,
                onCollapseSubmenu = onCollapseSubmenu,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun SettingsDrawerSubmenuPanel(
    selectedCategory: SettingsCategory?,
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
                onRequestTextEdit = onRequestTextEdit,
                actions = actions,
                isCompact = isCompact,
                onCollapseSubmenu = onCollapseSubmenu,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun SettingsDrawerEditSyncEffects(
    visible: Boolean,
    selectedCategory: SettingsCategory?,
    isEditingText: Boolean,
    activeEditingFieldKey: String?,
    onClearLocalEdit: () -> Unit,
    onEditingTextChange: (Boolean) -> Unit,
) {
    LaunchedEffect(isEditingText) {
        if (!isEditingText && activeEditingFieldKey != null) {
            onClearLocalEdit()
        }
    }
    LaunchedEffect(selectedCategory, visible) {
        if ((!visible || selectedCategory == null) && activeEditingFieldKey != null) {
            onClearLocalEdit()
            onEditingTextChange(false)
        }
    }
}

@Composable
private fun SettingsRailFocusEffects(
    visible: Boolean,
    isActiveDrawer: Boolean,
    selectedCategory: SettingsCategory?,
    lastSelectedCategory: SettingsCategory?,
    overlayRecoveryEpoch: Int,
    railHasFocus: Boolean,
    railEntries: List<SettingsRailEntry>,
    railListState: LazyListState,
    railFocusRequesters: Map<SettingsCategory, FocusRequester>,
    railFirstFocus: FocusRequester,
    onRememberSelectedCategory: (SettingsCategory) -> Unit,
) {
    val inputModeManager = LocalInputModeManager.current
    LaunchedEffect(visible, isActiveDrawer, selectedCategory) {
        if (!visible || !isActiveDrawer) return@LaunchedEffect
        if (selectedCategory != null) {
            onRememberSelectedCategory(selectedCategory)
        } else {
            val targetCategory = lastSelectedCategory ?: SettingsCategory.entries.first()
            val targetIndex = railEntries.indexOfFirst { it is SettingsRailEntry.Category && it.category == targetCategory }
            if (targetIndex >= 0 && railListState.layoutInfo.visibleItemsInfo.none { it.index == targetIndex }) {
                railListState.scrollToItem(targetIndex)
            }
            val target = railFocusRequesters[targetCategory] ?: railFirstFocus
            acquireFocusWithRetry(target, inputModeManager)
        }
    }
    LaunchedEffect(overlayRecoveryEpoch) {
        if (!shouldRecoverOverlayFocus(visible, isActiveDrawer && selectedCategory == null, overlayRecoveryEpoch, railHasFocus)) {
            return@LaunchedEffect
        }
        val visibleCategory =
            railListState.layoutInfo.visibleItemsInfo
                .mapNotNull { info -> (railEntries.getOrNull(info.index) as? SettingsRailEntry.Category)?.category }
                .firstOrNull()
        val target = (visibleCategory ?: lastSelectedCategory)?.let { railFocusRequesters[it] } ?: railFirstFocus
        acquireFocusWithRetry(target, inputModeManager)
    }
}

@Composable
private fun SettingsDrawerRailCard(
    railEntries: List<SettingsRailEntry>,
    railListState: LazyListState,
    selectedCategory: SettingsCategory?,
    isActiveDrawer: Boolean,
    data: SettingsScreenData,
    railFocusRequesters: Map<SettingsCategory, FocusRequester>,
    isCompact: Boolean,
    onRailFocusChanged: (Boolean) -> Unit,
    onSelectCategory: (SettingsCategory) -> Unit,
    onDismiss: () -> Unit,
) {
    val canReceiveFocus = isActiveDrawer && selectedCategory == null
    val widthModifier = if (isCompact) Modifier.fillMaxWidth(0.92f) else Modifier.width(270.dp)
    ConsoleGlassOverlayCard(
        contentPadding = PaddingValues(0.dp),
        modifier =
            widthModifier
                .fillMaxHeight()
                .onFocusChanged { onRailFocusChanged(it.hasFocus) }
                .blockFocusEntry(blocked = !canReceiveFocus)
                .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.ui_settings), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(48.dp).focusProperties { canFocus = canReceiveFocus },
            ) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.ui_close_settings), modifier = Modifier.size(18.dp))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        val railScope = rememberCoroutineScope()
        val firstRailScrollMod =
            Modifier.scrollToTopOnFocus(
                isScrolledPastTop = {
                    shouldScrollToHeaderOnUp(railListState.firstVisibleItemIndex, railListState.firstVisibleItemScrollOffset)
                },
                onScrollToTop = { railScope.launch { railListState.animateScrollToItem(0) } },
            )
        LazyColumn(
            state = railListState,
            contentPadding = PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 32.dp),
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
                            color = MaterialTheme.colorScheme.primary,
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
                            canReceiveFocus = canReceiveFocus,
                            statusDotActive = dotActive,
                            modifier =
                                Modifier
                                    .focusRequester(railFocusRequesters.getValue(cat))
                                    .let { if (entry.isFirst) it.then(firstRailScrollMod) else it },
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
    canReceiveFocus: Boolean,
    statusDotActive: Boolean?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    val focusBrush = consoleFocusGradientBrush()
    val selectedBrush = consoleSelectedBorderBrush()
    val bg =
        when {
            selected -> primary.copy(alpha = 0.24f)
            focused -> primary.copy(alpha = 0.16f)
            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f)
        }
    val border =
        when {
            focused -> BorderStroke(2.dp, focusBrush)
            selected -> BorderStroke(1.dp, selectedBrush)
            else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = border,
        modifier =
            modifier
                .fillMaxWidth()
                .focusProperties { canFocus = canReceiveFocus }
                .onFocusChanged { focused = it.isFocused },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                tint = if (selected || focused) primary else MaterialTheme.colorScheme.onSurfaceVariant,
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
                val onlineColor = LocalOdinSemanticColors.current.statusOnline
                Box(
                    modifier =
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (statusDotActive) onlineColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)),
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
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
    var submenuHasFocus by remember(category) { mutableStateOf(false) }

    LaunchedEffect(category, isActiveDrawer) {
        if (!isActiveDrawer) return@LaunchedEffect
        val acquired = acquireFocusWithRetry(detailFirstFocus, inputModeManager)
        if (!acquired) {
            acquireFocusWithRetry(backButtonFocus, inputModeManager)
        }
    }
    LaunchedEffect(overlayRecoveryEpoch) {
        if (!shouldRecoverOverlayFocus(isVisible = true, isActiveDrawer, overlayRecoveryEpoch, submenuHasFocus)) {
            return@LaunchedEffect
        }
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
                .onFocusChanged { submenuHasFocus = it.hasFocus }
                .topmostFocusClamp(isActiveDrawer)
                .pointerInput(Unit) { detectTapGestures { } },
    ) {
        SettingsSubmenuHeader(
            category = category,
            backButtonFocus = backButtonFocus,
            onCollapseSubmenu = onCollapseSubmenu,
            onDismiss = onDismiss,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        Spacer(Modifier.height(4.dp))
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 36.dp),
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

@Composable
private fun SettingsSubmenuHeader(
    category: SettingsCategory,
    backButtonFocus: FocusRequester,
    onCollapseSubmenu: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ConsoleGlassPill(
            selected = false,
            onClick = onCollapseSubmenu,
            focusRequester = backButtonFocus,
            contentPadding = PaddingValues(6.dp),
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.ui_back_to_settings_categories),
                modifier = Modifier.size(18.dp),
            )
        }
        Icon(
            imageVector = category.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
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
        ConsoleGlassPill(
            selected = false,
            onClick = onDismiss,
            contentPadding = PaddingValues(6.dp),
            modifier = Modifier.size(36.dp),
        ) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.ui_close_settings), modifier = Modifier.size(18.dp))
        }
    }
}
