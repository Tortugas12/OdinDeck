package dev.odindeck.launcher.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.ui.AppsDrawerActions
import dev.odindeck.launcher.ui.apps.AppDrawerContent
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry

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
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(tween(220)) { -it } + fadeIn(tween(180)),
        exit = slideOutHorizontally(tween(180)) { -it } + fadeOut(tween(150)),
        modifier =
            modifier
                .align(Alignment.CenterStart)
                .padding(top = 16.dp, bottom = 16.dp, start = 16.dp)
                .fillMaxHeight()
                .fillMaxWidth(0.56f),
    ) {
        val drawerFirstFocus = remember { FocusRequester() }
        val inputModeManager = LocalInputModeManager.current
        LaunchedEffect(visible, isActiveDrawer) {
            if (visible && isActiveDrawer) {
                acquireFocusWithRetry(drawerFirstFocus, inputModeManager)
            }
        }
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                gridColumns = 4,
                onFocusApp = onFocusApp,
                externalMenuApp = externalMenuApp,
                onRequestAppOptions = onRequestAppOptions,
                onDismissExternalMenu = onDismissExternalMenu,
                initialFocusRequester = drawerFirstFocus,
                modifier =
                    Modifier.focusProperties {
                        onExit = {
                            if (isActiveDrawer) {
                                cancelFocusChange()
                            }
                        }
                    },
            )
        }
    }
}
