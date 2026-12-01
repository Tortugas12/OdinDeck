package dev.odindeck.launcher.ui.settings

enum class SettingsFocusZone {
    CATEGORY_RAIL,
    DETAIL_PANE,
}

data class SettingsFocusState(
    val zone: SettingsFocusZone = SettingsFocusZone.CATEGORY_RAIL,
    val selectedCategoryName: String = DEFAULT_CATEGORY,
    val editingFieldKey: String? = null,
) {
    companion object {
        const val DEFAULT_CATEGORY = "ROMM_BIOS"
    }
}

enum class SettingsBackOutcome {
    CLOSED_KEYBOARD_AND_DESELECTED_FIELD,
    RETURNED_TO_CATEGORY_RAIL,
    EXIT_SETTINGS,
}

data class SettingsBackResult(
    val state: SettingsFocusState,
    val outcome: SettingsBackOutcome,
)

/**
 * Pure two-zone Settings focus state machine with a deterministic 3-level Back hierarchy:
 * 1. Editing text field -> closes keyboard & deselects field (stays in DETAIL_PANE)
 * 2. Inside DETAIL_PANE -> returns focus to the active category in CATEGORY_RAIL
 * 3. Inside CATEGORY_RAIL -> exits Settings back to the prior tab & cursor position
 */
object SettingsFocusReducer {
    fun initial(initialSection: String? = null): SettingsFocusState =
        SettingsFocusState(
            zone = SettingsFocusZone.CATEGORY_RAIL,
            selectedCategoryName = initialSection?.takeIf(String::isNotBlank) ?: SettingsFocusState.DEFAULT_CATEGORY,
            editingFieldKey = null,
        )

    fun onCategoryActivated(
        state: SettingsFocusState,
        categoryName: String,
    ): SettingsFocusState =
        state.copy(
            zone = SettingsFocusZone.DETAIL_PANE,
            selectedCategoryName = categoryName,
            editingFieldKey = null,
        )

    fun onCategoryPreviewFocused(
        state: SettingsFocusState,
        categoryName: String,
    ): SettingsFocusState =
        state.copy(
            zone = SettingsFocusZone.CATEGORY_RAIL,
            selectedCategoryName = categoryName,
            editingFieldKey = null,
        )

    fun onCategoryCycled(
        state: SettingsFocusState,
        categoryName: String,
    ): SettingsFocusState =
        state.copy(
            selectedCategoryName = categoryName,
            editingFieldKey = null,
        )

    fun onEnterTextEdit(
        state: SettingsFocusState,
        fieldKey: String,
    ): SettingsFocusState =
        state.copy(
            zone = SettingsFocusZone.DETAIL_PANE,
            editingFieldKey = fieldKey,
        )

    fun onExitTextEdit(state: SettingsFocusState): SettingsFocusState = state.copy(editingFieldKey = null)

    fun onBack(state: SettingsFocusState): SettingsBackResult =
        when {
            state.editingFieldKey != null ->
                SettingsBackResult(
                    state = state.copy(editingFieldKey = null),
                    outcome = SettingsBackOutcome.CLOSED_KEYBOARD_AND_DESELECTED_FIELD,
                )
            state.zone == SettingsFocusZone.DETAIL_PANE ->
                SettingsBackResult(
                    state = state.copy(zone = SettingsFocusZone.CATEGORY_RAIL),
                    outcome = SettingsBackOutcome.RETURNED_TO_CATEGORY_RAIL,
                )
            else ->
                SettingsBackResult(
                    state = state,
                    outcome = SettingsBackOutcome.EXIT_SETTINGS,
                )
        }
}
