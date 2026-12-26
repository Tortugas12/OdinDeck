package dev.odindeck.launcher.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.ui.AppsDrawerActions
import dev.odindeck.launcher.ui.apps.AppDrawerContent
import dev.odindeck.launcher.ui.input.LocalExternalPresentationHost
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import dev.odindeck.launcher.ui.input.topmostFocusClamp

private const val COMPACT_WIDTH_THRESHOLD_DP = 600

internal fun shouldRequestAppDrawerFocus(
    visible: Boolean,
    isActiveDrawer: Boolean,
    hasFocus: Boolean,
): Boolean = visible && isActiveDrawer && !hasFocus

@Composable
fun BoxScope.AppDrawerOverlay(
    visible: Boolean,
    apps: List<InstalledAppItem>,
    initialCategory: AppCategory?,
    actions: AppsDrawerActions,
    onFocusApp: (InstalledAppItem?) -> Unit,
    externalMenuApp: InstalledAppItem?,
    onRequestAppOptions: (InstalledAppItem) -> Unit,
    onDismissExternalMenu: () -> Unit,
    modifier: Modifier = Modifier,
    isActiveDrawer: Boolean = visible,
) {
    val horizontalPadding =
        resolveDrawerStereoHorizontalPaddingDp(
            dev.odindeck.launcher.ui.companion.LocalSbsStereoActive.current,
            16,
        ).dp
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(tween(260)) { it } + fadeIn(tween(200)),
        exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160)),
        modifier =
            modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp, start = horizontalPadding, end = horizontalPadding)
                .widthIn(max = 860.dp)
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.86f),
    ) {
        val drawerFirstFocus = remember { FocusRequester() }
        val inputModeManager = LocalInputModeManager.current
        val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
        val windowInfo = LocalWindowInfo.current
        val isExternalPresentation = LocalExternalPresentationHost.current
        val hasAppsLoaded = apps.isNotEmpty()
        var drawerHasFocus by remember { mutableStateOf(false) }
        val gridColumns = if (LocalConfiguration.current.screenWidthDp >= COMPACT_WIDTH_THRESHOLD_DP) 5 else 4
        LaunchedEffect(visible, isActiveDrawer, hasAppsLoaded, windowInfo.isWindowFocused) {
            if (shouldRequestAppDrawerFocus(visible, isActiveDrawer, drawerHasFocus)) {
                acquireFocusWithRetry(
                    focusRequester = drawerFirstFocus,
                    inputModeManager = inputModeManager,
                    isWindowFocused = { windowInfo.isWindowFocused || isExternalPresentation },
                )
            }
        }
        LaunchedEffect(overlayRecoveryEpoch) {
            if (shouldRecoverOverlayFocus(visible, isActiveDrawer, overlayRecoveryEpoch, drawerHasFocus)) {
                acquireFocusWithRetry(
                    focusRequester = drawerFirstFocus,
                    inputModeManager = inputModeManager,
                    isWindowFocused = { windowInfo.isWindowFocused || isExternalPresentation },
                )
            }
        }
        ConsoleGlassOverlayCard(
            contentPadding = PaddingValues(0.dp),
            modifier =
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { } }
                    .focusProperties { canFocus = false },
        ) {
            AppDrawerContent(
                apps = apps,
                initialCategory = initialCategory,
                actions = actions,
                gridColumns = gridColumns,
                onFocusApp = onFocusApp,
                externalMenuApp = externalMenuApp,
                onRequestAppOptions = onRequestAppOptions,
                onDismissExternalMenu = onDismissExternalMenu,
                initialFocusRequester = drawerFirstFocus,
                renderOptionsDialogInline = false,
                modifier =
                    Modifier
                        .onFocusChanged { drawerHasFocus = it.hasFocus }
                        .topmostFocusClamp(isActiveDrawer),
            )
        }
    }
}
