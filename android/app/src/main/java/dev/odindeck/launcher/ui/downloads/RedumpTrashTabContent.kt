package dev.odindeck.launcher.ui.downloads

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.redump.RedumpTrashItemDto
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.scrollToTopOnFocus
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
internal fun RedumpTrashTabContent(
    state: RedumpImporterUiState,
    headerFirstFocus: FocusRequester,
    contentFirstFocus: FocusRequester,
    onRefresh: () -> Unit,
    onRestoreItem: (String) -> Unit,
    onEmptyTrash: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showEmptyTrashDialog by remember { mutableStateOf(false) }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding),
    ) {
        RedumpTrashHeaderRow(
            itemCount = state.trashItems.size,
            isLoading = state.isTrashLoading,
            canEmptyTrash = state.permissions.canEmptyTrash,
            isBusy = state.busyActionKey != null,
            headerFirstFocus = headerFirstFocus,
            primaryFocus = if (state.trashItems.isEmpty()) contentFirstFocus else null,
            onRefresh = onRefresh,
            onRequestEmptyTrash = { showEmptyTrashDialog = true },
        )
        state.trashError?.takeIf { it.isNotBlank() }?.let { err ->
            Spacer(Modifier.height(8.dp))
            Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(10.dp))
        if (state.trashItems.isEmpty()) {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.DeleteOutline,
                title = if (state.isTrashLoading) "Loading Trash..." else "Trash Is Empty",
                message = "Soft-deleted ROMs in /library/.trash appear here until restored or permanently purged.",
            )
        } else {
            val listState = rememberLazyListState()
            val coroutineScope = rememberCoroutineScope()
            val topScrollMod =
                Modifier.scrollToTopOnFocus(
                    isScrolledPastTop = {
                        shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
                    },
                    onScrollToTop = { coroutineScope.launch { listState.animateScrollToItem(0) } },
                )
            LazyColumn(
                state = listState,
                contentPadding = ConsoleScreenChrome.ListContentPadding,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(
                    items = state.trashItems,
                    key = { index, item -> "${item.id}:$index" },
                ) { index, item ->
                    Box(modifier = if (index == 0) topScrollMod else Modifier) {
                        RedumpTrashItemCard(
                            item = item,
                            isBusy = state.busyActionKey != null,
                            primaryFocus = if (index == 0) contentFirstFocus else null,
                            upFocus = if (index == 0) headerFirstFocus else null,
                            onRestore = { onRestoreItem(item.id) },
                        )
                    }
                }
            }
        }
    }

    if (showEmptyTrashDialog) {
        EmptyTrashConfirmDialog(
            itemCount = state.trashItems.size,
            onDismiss = { showEmptyTrashDialog = false },
            onConfirm = {
                showEmptyTrashDialog = false
                onEmptyTrash()
            },
        )
    }
}

@Composable
private fun RedumpTrashHeaderRow(
    itemCount: Int,
    isLoading: Boolean,
    canEmptyTrash: Boolean,
    isBusy: Boolean,
    headerFirstFocus: FocusRequester,
    primaryFocus: FocusRequester?,
    onRefresh: () -> Unit,
    onRequestEmptyTrash: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "$itemCount item${if (itemCount == 1) "" else "s"} in Trash",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ConsoleTonalButton(
                onClick = onRefresh,
                focusRequester = primaryFocus,
                modifier = Modifier.focusProperties { up = headerFirstFocus },
            ) { Text(if (isLoading) stringResource(R.string.ui_refreshing) else stringResource(R.string.ui_refresh)) }
            if (canEmptyTrash && itemCount > 0) {
                ConsoleOutlinedButton(
                    onClick = onRequestEmptyTrash,
                    enabled = !isBusy,
                    modifier = Modifier.focusProperties { up = headerFirstFocus },
                ) { Text(stringResource(R.string.ui_delete_permanently)) }
            }
        }
    }
}

@Composable
private fun RedumpTrashItemCard(
    item: RedumpTrashItemDto,
    isBusy: Boolean,
    primaryFocus: FocusRequester?,
    upFocus: FocusRequester?,
    onRestore: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName.ifBlank { item.originalRelPath },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta =
                    buildList {
                        if (item.systemSlug.isNotBlank()) add(item.systemSlug.uppercase(Locale.US))
                        add(formatRedumpBytes(item.sizeBytes))
                        item.deletedByUsername?.takeIf { it.isNotBlank() }?.let { add("By $it") }
                        if (item.timeRemaining.isNotBlank()) add(item.timeRemaining)
                    }.joinToString("  •  ")
                Text(text = meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (item.canRestore) {
                val upModifier = if (upFocus != null) Modifier.focusProperties { up = upFocus } else Modifier
                ConsoleTonalButton(
                    onClick = onRestore,
                    enabled = !isBusy,
                    focusRequester = primaryFocus,
                    modifier = upModifier,
                ) { Text(stringResource(R.string.ui_restore)) }
            }
        }
    }
}

@Composable
private fun EmptyTrashConfirmDialog(
    itemCount: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val initialFocus = rememberDialogInitialFocusRequester("redump_empty_trash")
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = { Text(stringResource(R.string.ui_delete_permanently_2)) },
        text = {
            Text(
                "Permanently delete all $itemCount item${if (itemCount == 1) "" else "s"} in /library/.trash? " +
                    "This action cannot be undone.",
            )
        },
        confirmButton = {
            ConsoleButton(onClick = onConfirm, focusRequester = initialFocus) { Text(stringResource(R.string.ui_empty_trash)) }
        },
        dismissButton = {
            ConsoleOutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.ui_cancel)) }
        },
    )
}
