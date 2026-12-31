@file:Suppress("MatchingDeclarationName")

package dev.odindeck.launcher.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.model.CompletionStatus
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTextButton
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons

data class EditableGameMetadata(
    val title: String,
    val sortTitle: String,
    val summary: String?,
    val completionStatus: CompletionStatus,
    val developer: String?,
    val publisher: String?,
    val releaseYear: Int?,
    val genres: String?,
    val rating: Float?,
    val clearLogoUrl: String?,
    val customCoverPath: String?,
    val customHeroPath: String?,
)

private class MetadataEditorState(
    game: GameItem,
) {
    var title by mutableStateOf(game.title)
    var sortTitle by mutableStateOf(game.sortTitle)
    var developer by mutableStateOf(game.developer.orEmpty())
    var publisher by mutableStateOf(game.publisher.orEmpty())
    var releaseYearText by mutableStateOf(game.releaseYear?.toString().orEmpty())
    var genres by mutableStateOf(game.genres.orEmpty())
    var summary by mutableStateOf(game.summary.orEmpty())
    var status by mutableStateOf(game.completionStatus)
    var clearLogoUrl by mutableStateOf(game.clearLogoUrl.orEmpty())
    var customCoverPath by mutableStateOf(game.customCoverPath)
    var customHeroPath by mutableStateOf(game.customHeroPath)
    var activeEditingField by mutableStateOf<String?>(null)

    fun toMetadata(original: GameItem): EditableGameMetadata {
        val cleanTitle = title.trim().ifBlank { original.title }
        val cleanSort = sortTitle.trim().ifBlank { cleanTitle.lowercase() }
        return EditableGameMetadata(
            title = cleanTitle,
            sortTitle = cleanSort,
            summary = summary.trim().takeIf { it.isNotBlank() },
            completionStatus = status,
            developer = developer.trim().takeIf { it.isNotBlank() },
            publisher = publisher.trim().takeIf { it.isNotBlank() },
            releaseYear = releaseYearText.toIntOrNull()?.takeIf { it in 1970..2099 },
            genres = genres.trim().takeIf { it.isNotBlank() },
            rating = original.rating,
            clearLogoUrl = clearLogoUrl.trim().takeIf { it.isNotBlank() },
            customCoverPath = customCoverPath,
            customHeroPath = customHeroPath,
        )
    }
}

@Composable
fun EditGameMetadataDialog(
    game: GameItem,
    onSave: (EditableGameMetadata) -> Unit,
    onPickLocalCover: () -> Unit = {},
    onPickLocalHero: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val initialFocus = rememberDialogInitialFocusRequester("edit_meta_${game.id}")
    val state = remember(game.id) { MetadataEditorState(game) }

    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = { Text(stringResource(R.string.ui_edit_game_metadata), fontWeight = FontWeight.Bold) },
        text = {
            EditGameMetadataForm(
                state = state,
                initialFocus = initialFocus,
                onPickLocalCover = onPickLocalCover,
                onPickLocalHero = onPickLocalHero,
            )
        },
        confirmButton = {
            ConsoleButton(onClick = { onSave(state.toMetadata(game)) }) { Text(stringResource(R.string.ui_save)) }
        },
        dismissButton = {
            ConsoleTextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_cancel)) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditGameMetadataForm(
    state: MetadataEditorState,
    initialFocus: FocusRequester,
    onPickLocalCover: () -> Unit,
    onPickLocalHero: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "edit_title") {
            ConsoleTextField(
                fieldKey = "meta_title",
                value = state.title,
                onValueChange = { state.title = it },
                label = stringResource(R.string.ui_title),
                activeEditingFieldKey = state.activeEditingField,
                onRequestEdit = { state.activeEditingField = it },
                focusRequester = initialFocus,
            )
        }
        item(key = "edit_sort_title") {
            ConsoleTextField(
                fieldKey = "meta_sort",
                value = state.sortTitle,
                onValueChange = { state.sortTitle = it },
                label = stringResource(R.string.ui_sort_title),
                activeEditingFieldKey = state.activeEditingField,
                onRequestEdit = { state.activeEditingField = it },
            )
        }
        item(key = "edit_dev_year") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ConsoleTextField(
                    fieldKey = "meta_dev",
                    value = state.developer,
                    onValueChange = { state.developer = it },
                    label = stringResource(R.string.ui_developer),
                    activeEditingFieldKey = state.activeEditingField,
                    onRequestEdit = { state.activeEditingField = it },
                    modifier = Modifier.weight(1f),
                )
                ReleaseYearField(state, Modifier.weight(0.55f))
            }
        }
        item(key = "edit_pub_genres") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ConsoleTextField(
                    fieldKey = "meta_pub",
                    value = state.publisher,
                    onValueChange = { state.publisher = it },
                    label = stringResource(R.string.ui_publisher),
                    activeEditingFieldKey = state.activeEditingField,
                    onRequestEdit = { state.activeEditingField = it },
                    modifier = Modifier.weight(1f),
                )
                ConsoleTextField(
                    fieldKey = "meta_genres",
                    value = state.genres,
                    onValueChange = { state.genres = it },
                    label = stringResource(R.string.ui_genres),
                    activeEditingFieldKey = state.activeEditingField,
                    onRequestEdit = { state.activeEditingField = it },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item(key = "edit_summary") {
            ConsoleTextField(
                fieldKey = "meta_summary",
                value = state.summary,
                onValueChange = { state.summary = it },
                label = stringResource(R.string.ui_description),
                activeEditingFieldKey = state.activeEditingField,
                onRequestEdit = { state.activeEditingField = it },
                singleLine = false,
            )
        }
        item(key = "edit_status") {
            MetadataStatusSection(selected = state.status, onSelect = { state.status = it })
        }
        item(key = "edit_artwork") {
            MetadataArtworkSection(state = state, onPickLocalCover = onPickLocalCover, onPickLocalHero = onPickLocalHero)
        }
    }
}

@Composable
private fun ReleaseYearField(
    state: MetadataEditorState,
    modifier: Modifier,
) {
    ConsoleTextField(
        fieldKey = "meta_year",
        value = state.releaseYearText,
        onValueChange = { state.releaseYearText = it },
        allowedText = { it.filter(Char::isDigit).take(4) },
        label = stringResource(R.string.ui_year),
        activeEditingFieldKey = state.activeEditingField,
        onRequestEdit = { state.activeEditingField = it },
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetadataStatusSection(
    selected: CompletionStatus,
    onSelect: (CompletionStatus) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.ui_completion_status),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CompletionStatus.entries.forEach { option ->
                if (option == selected) {
                    ConsoleButton(onClick = { onSelect(option) }) { Text(option.label) }
                } else {
                    ConsoleOutlinedButton(onClick = { onSelect(option) }) { Text(option.label) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetadataArtworkSection(
    state: MetadataEditorState,
    onPickLocalCover: () -> Unit,
    onPickLocalHero: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.ui_artwork_overrides),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ConsoleTextField(
            fieldKey = "meta_logo",
            value = state.clearLogoUrl,
            onValueChange = { state.clearLogoUrl = it },
            label = stringResource(R.string.ui_clear_logo_url_path),
            activeEditingFieldKey = state.activeEditingField,
            onRequestEdit = { state.activeEditingField = it },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ConsoleTonalButton(onClick = onPickLocalCover) { Text(stringResource(R.string.ui_pick_local_cover)) }
            ConsoleTonalButton(onClick = onPickLocalHero) { Text(stringResource(R.string.ui_pick_local_hero)) }
            if (!state.customCoverPath.isNullOrBlank()) {
                ConsoleOutlinedButton(onClick = { state.customCoverPath = null }) { Text(stringResource(R.string.ui_reset_cover)) }
            }
            if (!state.customHeroPath.isNullOrBlank()) {
                ConsoleOutlinedButton(onClick = { state.customHeroPath = null }) { Text(stringResource(R.string.ui_reset_hero)) }
            }
        }
    }
}
