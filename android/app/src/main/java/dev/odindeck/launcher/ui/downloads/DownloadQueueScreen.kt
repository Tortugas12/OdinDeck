package dev.odindeck.launcher.ui.downloads

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.download.DownloadProgress
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.theme.LocalThemePack

private const val DOWNLOADS_SCREEN_KEY = "tab:DOWNLOADS"

@Composable
fun DownloadQueueScreen(
    tasks: List<DownloadTaskEntity>,
    liveProgress: Map<String, DownloadProgress>,
    freeStorageBytes: Long,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val freeGb = freeStorageBytes / (1024.0 * 1024.0 * 1024.0)
    val focusMemory = LocalFocusMemoryStore.current
    val saved = remember { focusMemory.get(DOWNLOADS_SCREEN_KEY) }
    val listState =
        rememberLazyListState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    DisposableEffect(listState) {
        onDispose {
            focusMemory.recordScroll(
                DOWNLOADS_SCREEN_KEY,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
            )
        }
    }
    val stageRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val targetIndex = remember(tasks, stageRestoreEpoch) { focusMemory.resolveTargetIndex(DOWNLOADS_SCREEN_KEY, tasks.map { it.taskId }) }
    val initialFocus = remember { FocusRequester() }
    RequestInitialFocus(focusRequester = initialFocus, key = "tab:DOWNLOADS", enabled = tasks.isNotEmpty())

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                .padding(top = ConsoleScreenChrome.ScreenTopPadding),
    ) {
        ConsoleTabHeader(
            title = "Downloads",
            subtitle = "Free Storage: %.1f GB".format(freeGb),
        )
        Spacer(Modifier.height(14.dp))
        if (tasks.isEmpty()) {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.Download,
                title = "No Active Downloads",
                message = "Download ROMs from RomM in All Games or Systems to track progress, pause, or resume here.",
            )
        } else {
            LazyColumn(
                state = listState,
                contentPadding = ConsoleScreenChrome.ListContentPadding,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(tasks, key = { _, t -> t.taskId }) { index, task ->
                    val live = liveProgress[task.taskId]
                    val downloaded = live?.bytesDownloaded ?: task.bytesDownloaded
                    val total = live?.totalBytes ?: task.totalBytes
                    val fraction = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    DownloadTaskCard(
                        task = task,
                        fraction = fraction,
                        onPause = onPause,
                        onResume = onResume,
                        onCancel = onCancel,
                        onFocused = { focusMemory.recordFocus(DOWNLOADS_SCREEN_KEY, task.taskId) },
                        primaryFocus = if (index == targetIndex) initialFocus else null,
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTaskEntity,
    fraction: Float,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onFocused: () -> Unit,
    primaryFocus: FocusRequester?,
) {
    val pack = LocalThemePack.current
    var cardHasFocus by remember { mutableStateOf(false) }
    val cornerRadius = ConsoleScreenChrome.CardCornerRadius

    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = pack.surfaceOpacity),
        border = if (!cardHasFocus) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        modifier =
            Modifier
                .fillMaxWidth()
                .consoleFocusRing(
                    isFocused = cardHasFocus,
                    cornerRadius = cornerRadius,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ).onFocusChanged {
                    cardHasFocus = it.hasFocus
                    if (it.hasFocus) onFocused()
                },
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(task.gameTitle, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(task.status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            task.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val canPause = task.status == DownloadStatus.DOWNLOADING.name || task.status == DownloadStatus.QUEUED.name
                val canResume = task.status == DownloadStatus.PAUSED.name || task.status == DownloadStatus.FAILED.name
                val canCancel = task.status != DownloadStatus.COMPLETED.name && task.status != DownloadStatus.CANCELLED.name
                if (canPause) {
                    ConsoleTonalButton(
                        onClick = { onPause(task.taskId) },
                        focusRequester = primaryFocus,
                    ) { Text("Pause") }
                }
                if (canResume) {
                    ConsoleTonalButton(
                        onClick = { onResume(task.taskId) },
                        focusRequester = if (!canPause) primaryFocus else null,
                    ) { Text("Resume") }
                }
                if (canCancel) {
                    ConsoleOutlinedButton(
                        onClick = { onCancel(task.taskId) },
                        focusRequester = if (!canPause && !canResume) primaryFocus else null,
                    ) { Text("Cancel") }
                }
            }
        }
    }
}
