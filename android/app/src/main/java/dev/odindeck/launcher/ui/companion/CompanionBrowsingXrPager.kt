package dev.odindeck.launcher.ui.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.display.CompanionCommand
import dev.odindeck.launcher.core.display.CompanionDisplayState
import kotlinx.coroutines.launch

internal fun browsingCompanionLabelsFor(hasXrBeast: Boolean): List<String> =
    if (hasXrBeast) {
        listOf("VITURE Beast", "Inspector")
    } else {
        listOf("Inspector")
    }

@Composable
internal fun CompanionBrowsingHost(
    state: CompanionDisplayState,
    onCommand: (CompanionCommand) -> Unit,
    onOpenAppDrawer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasXrBeast = state.xrState?.isConnected == true
    if (!hasXrBeast) {
        CompanionBrowsingInspector(
            game = state.focusedGame,
            isDimmed = state.isDimmed,
            onCommand = onCommand,
            modifier = modifier,
            onOpenAppDrawer = onOpenAppDrawer,
        )
        return
    }
    val labels = remember { browsingCompanionLabelsFor(hasXrBeast = true) }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { labels.size })
    val pagerScope = rememberCoroutineScope()
    LaunchedEffect(hasXrBeast) {
        pagerState.scrollToPage(0)
    }
    Surface(
        color = Color.Black,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            InGameDeckTopBar(
                labels = labels,
                activePage = pagerState.currentPage,
                isDimmed = state.isDimmed,
                onSelectPage = { page -> pagerScope.launch { pagerState.animateScrollToPage(page) } },
                onOpenAppDrawer = onOpenAppDrawer,
                onCommand = onCommand,
            )
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { page ->
                when (page) {
                    0 -> VitureBeastInGameCard(state = state, onCommand = onCommand)
                    else ->
                        CompanionBrowsingInspector(
                            game = state.focusedGame,
                            isDimmed = state.isDimmed,
                            onCommand = onCommand,
                            onOpenAppDrawer = onOpenAppDrawer,
                        )
                }
            }
        }
    }
}
