package dev.odindeck.launcher.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.model.GameCollection
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons

@Composable
fun AssignGameCollectionsDialog(
    game: GameItem,
    collections: List<GameCollection>,
    onToggleGameInCollection: (collectionId: String, gameId: String) -> Unit,
    onCreateCollection: (name: String, initialGameId: String) -> Unit,
    onManageCollections: () -> Unit,
    onDismiss: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val primaryFocus = rememberDialogInitialFocusRequester("assign:${game.id}")
    var newName by remember { mutableStateOf("") }
    var editingKey by remember { mutableStateOf<String?>(null) }

    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        title = {
            Text(
                text = stringResource(R.string.ui_collections, game.title),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            AssignCollectionsBody(
                game = game,
                collections = collections,
                newName = newName,
                editingKey = editingKey,
                primaryFocus = primaryFocus,
                onNewNameChange = { newName = it },
                onEditingKeyChange = { editingKey = it },
                onToggle = onToggleGameInCollection,
                onCreate = {
                    val trimmed = newName.trim()
                    if (trimmed.isNotBlank()) {
                        onCreateCollection(trimmed, game.id)
                        newName = ""
                    }
                },
            )
        },
        dismissButton = {
            ConsoleOutlinedButton(onClick = onManageCollections) { Text(stringResource(R.string.ui_manage_all)) }
        },
        confirmButton = {
            ConsoleTextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_done)) }
        },
    )
}

internal enum class AssignCollectionsInitialFocusTarget {
    NEW_NAME_FIELD,
    FIRST_COLLECTION_TOGGLE,
}

internal fun resolveAssignCollectionsInitialFocusTarget(hasCollections: Boolean): AssignCollectionsInitialFocusTarget =
    if (hasCollections) {
        AssignCollectionsInitialFocusTarget.FIRST_COLLECTION_TOGGLE
    } else {
        AssignCollectionsInitialFocusTarget.NEW_NAME_FIELD
    }

@Composable
private fun AssignCollectionsBody(
    game: GameItem,
    collections: List<GameCollection>,
    newName: String,
    editingKey: String?,
    primaryFocus: FocusRequester,
    onNewNameChange: (String) -> Unit,
    onEditingKeyChange: (String?) -> Unit,
    onToggle: (collectionId: String, gameId: String) -> Unit,
    onCreate: () -> Unit,
) {
    val initialFocusTarget = resolveAssignCollectionsInitialFocusTarget(collections.isNotEmpty())
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            ConsoleTextField(
                fieldKey = "col_quick_create",
                value = newName,
                onValueChange = onNewNameChange,
                placeholder = stringResource(R.string.ui_new_collection_name),
                activeEditingFieldKey = editingKey,
                onRequestEdit = onEditingKeyChange,
                focusRequester =
                    if (initialFocusTarget == AssignCollectionsInitialFocusTarget.NEW_NAME_FIELD) primaryFocus else null,
                modifier = Modifier.weight(1f),
            )
            ConsoleTonalButton(
                onClick = onCreate,
                enabled = newName.isNotBlank(),
            ) {
                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.ui_add))
            }
        }
        if (collections.isEmpty()) {
            Text(
                text = stringResource(R.string.ui_no_custom_collections_yet_create_one_above),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
            ) {
                itemsIndexed(collections, key = { _, col -> col.id }) { index, col ->
                    val inCollection = game.id in col.gameIds
                    ConsoleSelectableButton(
                        selected = inCollection,
                        onClick = { onToggle(col.id, game.id) },
                        focusRequester =
                            if (index == 0 && initialFocusTarget == AssignCollectionsInitialFocusTarget.FIRST_COLLECTION_TOGGLE) {
                                primaryFocus
                            } else {
                                null
                            },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${col.name} (${col.gameIds.size})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (inCollection) {
                                Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ManageCollectionsDialog(
    collections: List<GameCollection>,
    onCreateCollection: (name: String) -> Unit,
    onRenameCollection: (collectionId: String, newName: String) -> Unit,
    onDeleteCollection: (collectionId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val primaryFocus = rememberDialogInitialFocusRequester("manage_collections")
    var newName by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var editingFieldKey by remember { mutableStateOf<String?>(null) }

    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        title = { Text(stringResource(R.string.ui_manage_collections), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ConsoleTextField(
                        fieldKey = "col_create_name",
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = stringResource(R.string.ui_collection_name),
                        activeEditingFieldKey = editingFieldKey,
                        onRequestEdit = { editingFieldKey = it },
                        focusRequester = if (collections.isEmpty()) primaryFocus else null,
                        modifier = Modifier.weight(1f),
                    )
                    ConsoleButton(
                        onClick = {
                            val trimmed = newName.trim()
                            if (trimmed.isNotBlank()) {
                                onCreateCollection(trimmed)
                                newName = ""
                            }
                        },
                        enabled = newName.isNotBlank(),
                    ) { Text(stringResource(R.string.ui_create)) }
                }
                ManageCollectionsList(
                    collections = collections,
                    editingId = editingId,
                    renameText = renameText,
                    editingFieldKey = editingFieldKey,
                    primaryFocus = primaryFocus,
                    onRenameTextChange = { renameText = it },
                    onEditingFieldChange = { editingFieldKey = it },
                    onStartRename = { col ->
                        editingId = col.id
                        renameText = col.name
                    },
                    onConfirmRename = { colId ->
                        onRenameCollection(colId, renameText)
                        editingId = null
                        editingFieldKey = null
                    },
                    onCancelRename = {
                        editingId = null
                        editingFieldKey = null
                    },
                    onDeleteCollection = onDeleteCollection,
                )
            }
        },
        confirmButton = {
            ConsoleTextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_close)) }
        },
    )
}

@Composable
private fun ManageCollectionsList(
    collections: List<GameCollection>,
    editingId: String?,
    renameText: String,
    editingFieldKey: String?,
    primaryFocus: FocusRequester,
    onRenameTextChange: (String) -> Unit,
    onEditingFieldChange: (String?) -> Unit,
    onStartRename: (GameCollection) -> Unit,
    onConfirmRename: (String) -> Unit,
    onCancelRename: () -> Unit,
    onDeleteCollection: (String) -> Unit,
) {
    if (collections.isEmpty()) {
        Text(
            text = stringResource(R.string.ui_no_custom_collections_created_yet),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
    ) {
        itemsIndexed(collections, key = { _, col -> col.id }) { index, col ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (editingId == col.id) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ConsoleTextField(
                            fieldKey = "col_rename_${col.id}",
                            value = renameText,
                            onValueChange = onRenameTextChange,
                            activeEditingFieldKey = editingFieldKey,
                            onRequestEdit = onEditingFieldChange,
                            modifier = Modifier.weight(1f),
                        )
                        ConsoleTonalButton(onClick = { onConfirmRename(col.id) }) {
                            Icon(Icons.Rounded.Check, stringResource(R.string.ui_save), modifier = Modifier.size(16.dp))
                        }
                        ConsoleOutlinedButton(onClick = onCancelRename) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.ui_cancel), modifier = Modifier.size(16.dp))
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(col.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                stringResource(R.string.ui_games, col.gameIds.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        ConsoleOutlinedButton(
                            onClick = { onStartRename(col) },
                            focusRequester = if (index == 0) primaryFocus else null,
                        ) {
                            Icon(Icons.Rounded.Edit, stringResource(R.string.ui_rename), modifier = Modifier.size(16.dp))
                        }
                        ConsoleOutlinedButton(onClick = { onDeleteCollection(col.id) }) {
                            Icon(
                                Icons.Rounded.Delete,
                                stringResource(R.string.ui_delete),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
