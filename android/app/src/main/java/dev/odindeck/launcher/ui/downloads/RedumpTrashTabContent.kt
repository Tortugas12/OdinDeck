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
import androidx.compose.ui.res.pluralStringResource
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
    val firstRestorable = state.trashItems.indexOfFirst { it.canRestore }
    val hasRestorable = firstRestorable >= 0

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
            refreshFocus = if (hasRestorable) headerFirstFocus else contentFirstFocus,
            onRefresh = onRefresh,
            onRequestEmptyTrash = { showEmptyTrashDialog = true },
        )
        val loadError = state.trashError?.takeIf { it.isNotBlank() }
        loadError?.let { err ->
            Spacer(Modifier.height(8.dp))
            Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(10.dp))
        if (state.trashItems.isEmpty() && loadError != null) {
            // Not known to be empty: the message above says why nothing is listed.
            Spacer(Modifier.height(10.dp))
        } else if (state.trashItems.isEmpty()) {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.DeleteOutline,
                title = stringResource(if (state.isTrashLoading) R.string.ui_loading_trash else R.string.ui_trash_is_empty),
                message = stringResource(R.string.ui_trash_help),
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
                            primaryFocus = if (index == firstRestorable) contentFirstFocus else null,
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
    refreshFocus: FocusRequester,
    onRefresh: () -> Unit,
    onRequestEmptyTrash: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = pluralStringResource(R.plurals.ui_items_in_trash, itemCount, itemCount),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ConsoleTonalButton(
                onClick = onRefresh,
                focusRequester = refreshFocus,
            ) { Text(stringResource(if (isLoading) R.string.ui_refreshing else R.string.ui_refresh)) }
            if (canEmptyTrash && itemCount > 0) {
                ConsoleOutlinedButton(
                    onClick = onRequestEmptyTrash,
                    enabled = !isBusy,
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
                val deletedBy = stringResource(R.string.ui_deleted_by)
                val meta =
                    buildList {
                        if (item.systemSlug.isNotBlank()) add(item.systemSlug.uppercase(Locale.US))
                        add(formatRedumpBytes(item.sizeBytes))
                        item.deletedByUsername?.takeIf { it.isNotBlank() }?.let { add(deletedBy.format(it)) }
                        if (item.timeRemaining.isNotBlank()) add(item.timeRemaining)
                    }.joinToString("  •  ")
                Text(text = meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (item.canRestore) {
                ConsoleTonalButton(
                    onClick = onRestore,
                    enabled = !isBusy,
                    focusRequester = primaryFocus,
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
                pluralStringResource(R.plurals.ui_empty_trash_question, itemCount, itemCount),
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
