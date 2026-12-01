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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.download.DownloadProgress
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.theme.LocalThemePack

@Composable
fun DownloadQueueScreen(
    tasks: List<DownloadTaskEntity>,
    liveProgress: Map<String, DownloadProgress>,
    freeStorageBytes: Long,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    @Suppress("UNUSED_VARIABLE")
    val ignoredBack = onBack
    val freeGb = freeStorageBytes / (1024.0 * 1024.0 * 1024.0)
    val firstFocus = remember { FocusRequester() }
    RequestInitialFocus(focusRequester = firstFocus, key = tasks.size, enabled = tasks.isNotEmpty())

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
                contentPadding = ConsoleScreenChrome.ListBottomPadding,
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
                        primaryFocus = if (index == 0) firstFocus else null,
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
                ).onFocusChanged { cardHasFocus = it.hasFocus },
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
                    FilledTonalButton(
                        onClick = { onPause(task.taskId) },
                        modifier = if (primaryFocus != null) Modifier.focusRequester(primaryFocus) else Modifier,
                    ) { Text("Pause") }
                }
                if (canResume) {
                    FilledTonalButton(
                        onClick = { onResume(task.taskId) },
                        modifier = if (primaryFocus != null && !canPause) Modifier.focusRequester(primaryFocus) else Modifier,
                    ) { Text("Resume") }
                }
                if (canCancel) {
                    OutlinedButton(
                        onClick = { onCancel(task.taskId) },
                        modifier =
                            if (primaryFocus != null && !canPause && !canResume) {
                                Modifier.focusRequester(primaryFocus)
                            } else {
                                Modifier
                            },
                    ) { Text("Cancel") }
                }
            }
        }
    }
}
