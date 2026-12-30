package dev.odindeck.launcher.ui.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.display.CompanionCommand
import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.CompanionMediaInspectorState
import dev.odindeck.launcher.core.media.CompanionMediaController
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.data.apps.InstalledAppItem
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
    focusedGame: GameItem? = null,
    focusedMedia: CompanionMediaInspectorState? = null,
    mediaSnapshot: MediaSessionSnapshot = MediaSessionSnapshot(),
    mediaController: CompanionMediaController? = null,
    installedApps: List<InstalledAppItem> = emptyList(),
) {
    val hasXrBeast = state.xrState?.isConnected == true
    var showMediaSheet by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (!hasXrBeast) {
                    CompanionBrowsingInspector(
                        game = focusedGame,
                        focusedMedia = focusedMedia,
                        isDimmed = state.isDimmed,
                        onCommand = onCommand,
                        onOpenAppDrawer = onOpenAppDrawer,
                    )
                } else {
                    CompanionBrowsingXrDeck(
                        state = state,
                        focusedGame = focusedGame,
                        focusedMedia = focusedMedia,
                        onCommand = onCommand,
                        onOpenAppDrawer = onOpenAppDrawer,
                    )
                }
            }
            if (
                shouldShowCompanionMiniPlayer(
                    mode = state.mode,
                    hasActiveSession = mediaSnapshot.activeSession != null,
                    isOnMediaTab = showMediaSheet,
                )
            ) {
                Box(modifier = Modifier.fillMaxWidth().background(Color.Black).padding(horizontal = 12.dp, vertical = 6.dp)) {
                    CompanionMiniPlayerStrip(
                        snapshot = mediaSnapshot,
                        mediaController = mediaController,
                        onOpenFullMedia = { showMediaSheet = true },
                    )
                }
            }
        }
        if (showMediaSheet) {
            BrowsingMediaQuickSheet(
                mediaSnapshot = mediaSnapshot,
                mediaController = mediaController,
                installedApps = installedApps,
                onDismiss = { showMediaSheet = false },
            )
        }
    }
}

@Composable
private fun CompanionBrowsingXrDeck(
    state: CompanionDisplayState,
    focusedGame: GameItem? = null,
    focusedMedia: CompanionMediaInspectorState? = null,
    onCommand: (CompanionCommand) -> Unit,
    onOpenAppDrawer: () -> Unit,
) {
    val labels = remember { browsingCompanionLabelsFor(hasXrBeast = true) }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { labels.size })
    val pagerScope = rememberCoroutineScope()
    LaunchedEffect(Unit) { pagerState.scrollToPage(0) }
    Surface(
        color = Color.Black,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxSize(),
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
                            game = focusedGame,
                            focusedMedia = focusedMedia,
                            isDimmed = state.isDimmed,
                            onCommand = onCommand,
                            onOpenAppDrawer = onOpenAppDrawer,
                            showStandaloneChrome = false,
                        )
                }
            }
        }
    }
}

@Composable
private fun BrowsingMediaQuickSheet(
    mediaSnapshot: MediaSessionSnapshot,
    mediaController: CompanionMediaController?,
    installedApps: List<InstalledAppItem>,
    onDismiss: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.85f))
                .focusProperties { canFocus = false }
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(12.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.ui_audio_controls), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TouchCircleIconButton(
                    Icons.Rounded.Close,
                    stringResource(R.string.ui_close_audio),
                    highlighted = false,
                    onClick = onDismiss,
                )
            }
            CompanionMediaTab(
                snapshot = mediaSnapshot,
                mediaController = mediaController,
                installedApps = installedApps,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
