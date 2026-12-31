package dev.odindeck.launcher.ui.components

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setText
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.ui.input.TypingFocus
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.blockFocusEntry
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing

private val RowCornerRadius = 14.dp

@Composable
fun ConsoleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) onFocused?.invoke()
    }
    Button(
        onClick = onClick,
        enabled = enabled,
        contentPadding = contentPadding,
        border = if (focused) BorderStroke(2.5.dp, consoleFocusGradientBrush()) else null,
        interactionSource = interactionSource,
        modifier = modifier.let { if (focusRequester != null) it.focusRequester(focusRequester) else it },
        content = content,
    )
}

/**
 * Focus-stable selectable button that preserves the exact same Button composable node identity
 * across selected/unselected state flips, preventing Compose from resetting focus to the root.
 */
@Composable
fun ConsoleSelectableButton(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) onFocused?.invoke()
    }
    val colors =
        ButtonDefaults.buttonColors(
            containerColor =
                if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
            contentColor =
                if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
        )
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = colors,
        border = if (focused) BorderStroke(2.5.dp, consoleFocusGradientBrush()) else null,
        interactionSource = interactionSource,
        contentPadding = contentPadding,
        modifier = modifier.let { if (focusRequester != null) it.focusRequester(focusRequester) else it },
        content = content,
    )
}

@Composable
fun ConsoleTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) onFocused?.invoke()
    }
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = contentPadding,
        border = if (focused) BorderStroke(2.5.dp, consoleFocusGradientBrush()) else null,
        interactionSource = interactionSource,
        modifier = modifier.let { if (focusRequester != null) it.focusRequester(focusRequester) else it },
        content = content,
    )
}

@Composable
fun ConsoleOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) onFocused?.invoke()
    }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = contentPadding,
        border = if (focused) BorderStroke(2.5.dp, consoleFocusGradientBrush()) else ButtonDefaults.outlinedButtonBorder(enabled),
        interactionSource = interactionSource,
        modifier = modifier.let { if (focusRequester != null) it.focusRequester(focusRequester) else it },
        content = content,
    )
}

@Composable
fun ConsoleTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) onFocused?.invoke()
    }
    TextButton(
        onClick = onClick,
        enabled = enabled,
        border = if (focused) BorderStroke(2.5.dp, consoleFocusGradientBrush()) else null,
        interactionSource = interactionSource,
        modifier = modifier.let { if (focusRequester != null) it.focusRequester(focusRequester) else it },
        content = content,
    )
}

@Composable
fun ConsoleFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
) {
    ConsoleGlassPill(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        focusRequester = focusRequester,
        onFocused = onFocused,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        leadingIcon?.invoke()
        CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.labelMedium) {
            label()
        }
    }
}

@Composable
fun ConsoleToggleRow(
    label: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    focusRequester: FocusRequester? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .switchSemantics(checked)
                .consoleClickable(
                    cornerRadius = RowCornerRadius,
                    interactionSource = interactionSource,
                    onClick = { onCheckedChange(!checked) },
                    focusRequester = focusRequester,
                ),
    ) {
        Surface(
            shape = RoundedCornerShape(RowCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .consoleFocusRing(
                        isFocused = focused,
                        cornerRadius = RowCornerRadius,
                        primaryColor = MaterialTheme.colorScheme.primary,
                        secondaryColor = MaterialTheme.colorScheme.secondary,
                    ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (subtitle != null) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
                }
                Switch(
                    checked = checked,
                    onCheckedChange = null,
                    modifier = Modifier.focusProperties { canFocus = false },
                )
            }
        }
    }
}

/** Tells accessibility services that a clickable row is a switch, and whether it is on. */
internal fun Modifier.switchSemantics(checked: Boolean): Modifier =
    semantics {
        role = Role.Switch
        toggleableState = ToggleableState(checked)
    }

@Composable
fun ConsoleStepperRow(
    label: String,
    fraction: Float,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
    firstFocusRequester: FocusRequester? = null,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ConsoleTonalButton(onClick = onDecrement, focusRequester = firstFocusRequester) {
                    StepperSymbol("−", stringResource(R.string.ui_decrease, label))
                }
                ConsoleTonalButton(onClick = onIncrement) { StepperSymbol("+", stringResource(R.string.ui_increase, label)) }
            }
        }
        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
    }
}

/** A − or + on a button, read out as what it does. */
@Composable
internal fun StepperSymbol(
    symbol: String,
    description: String,
) = Text(symbol, modifier = Modifier.clearAndSetSemantics { contentDescription = description })

private enum class TextFieldEditMode {
    NONE,
    GAMEPAD_OSK,
    SYSTEM_IME,
}

/**
 * Focus-first console text field that never pops up the IME or traps D-pad focus while browsing.
 * Opens the centered bottom-sheet Gamepad OSK in controller/SBS mode and uses a two-phase focus
 * handoff for system IME mode, restoring focus to this field cleanly when editing finishes.
 */
@Composable
fun ConsoleTextField(
    fieldKey: String,
    value: String,
    onValueChange: (String) -> Unit,
    activeEditingFieldKey: String?,
    onRequestEdit: (String?) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    isSecret: Boolean = false,
    allowedText: (String) -> String = { it },
) {
    val isEditing = activeEditingFieldKey == fieldKey
    val containerRequester = focusRequester ?: remember { FocusRequester() }
    val textFieldRequester = remember { FocusRequester() }
    val containerInteraction = remember { MutableInteractionSource() }
    val containerFocused by containerInteraction.collectIsFocusedAsState()
    val inputModeManager = LocalInputModeManager.current
    val sbsStereoActive = dev.odindeck.launcher.ui.companion.LocalSbsStereoActive.current
    val oskController = LocalConsoleOskController.current
    val insideDialogWindow = LocalInsideDialogWindow.current
    var editMode by remember(fieldKey) { mutableStateOf(TextFieldEditMode.NONE) }
    var wasSystemImeEditing by remember(fieldKey) { mutableStateOf(false) }
    var overlayMounted by remember(fieldKey) { mutableStateOf(true) }
    var textFieldCanFocus by remember(fieldKey) { mutableStateOf(false) }
    var pendingExitFocusDirection by remember(fieldKey) { mutableStateOf<FocusDirection?>(null) }
    val draft = rememberTextFieldDraft(fieldKey, value, isEditing)
    val onType: (String) -> Unit = { onValueChange(draft.type(allowedText(it))) }

    LaunchedEffect(isEditing) {
        editMode =
            if (!isEditing) {
                TextFieldEditMode.NONE
            } else if (editMode != TextFieldEditMode.NONE) {
                editMode
            } else {
                val isTouch = inputModeManager.inputMode == androidx.compose.ui.input.InputMode.Touch
                if (shouldAutoOpenGamepadOsk(sbsStereoActive, isTouch)) {
                    TextFieldEditMode.GAMEPAD_OSK
                } else {
                    TextFieldEditMode.SYSTEM_IME
                }
            }
    }

    val useSystemIme = isEditing && editMode == TextFieldEditMode.SYSTEM_IME
    val useGamepadOsk = isEditing && editMode == TextFieldEditMode.GAMEPAD_OSK

    ConsoleTextFieldFocusEffect(
        isEditing = useSystemIme,
        wasEditing = wasSystemImeEditing,
        pendingExitFocusDirection = pendingExitFocusDirection,
        textFieldRequester = textFieldRequester,
        containerRequester = containerRequester,
        onStateChange = { newWasEditing, newOverlayMounted, newTextFieldCanFocus, newPendingDir ->
            wasSystemImeEditing = newWasEditing
            overlayMounted = newOverlayMounted
            textFieldCanFocus = newTextFieldCanFocus
            pendingExitFocusDirection = newPendingDir
        },
    )

    ConsoleTextFieldOskHostEffect(
        fieldKey = fieldKey,
        draft = draft,
        label = label ?: placeholder,
        isSecret = isSecret,
        useGamepadOsk = useGamepadOsk,
        isExitingToNone = editMode == TextFieldEditMode.NONE,
        insideDialogWindow = insideDialogWindow,
        sbsStereoActive = sbsStereoActive,
        oskController = oskController,
        containerRequester = containerRequester,
        onValueChange = onType,
        onImeAction = onImeAction,
        onRequestEdit = onRequestEdit,
        onEditModeChange = { editMode = it },
    )

    ConsoleTextFieldInputBox(
        fieldKey = fieldKey,
        draft = draft,
        onType = onType,
        onFieldChange = { draft.type(it, allowedText)?.let(onValueChange) },
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        singleLine = singleLine,
        isSecret = isSecret,
        imeAction = imeAction,
        onImeAction = onImeAction,
        isEditing = isEditing,
        useSystemIme = useSystemIme,
        overlayMounted = overlayMounted,
        textFieldCanFocus = textFieldCanFocus,
        containerFocused = containerFocused,
        containerInteraction = containerInteraction,
        containerRequester = containerRequester,
        textFieldRequester = textFieldRequester,
        onRequestEdit = onRequestEdit,
        onPendingExitDirection = { pendingExitFocusDirection = it },
        modifier = modifier,
    )
}

@Composable
@Suppress("LongParameterList")
private fun ConsoleTextFieldOskHostEffect(
    fieldKey: String,
    draft: TextFieldDraft,
    label: String?,
    isSecret: Boolean,
    useGamepadOsk: Boolean,
    isExitingToNone: Boolean,
    insideDialogWindow: Boolean,
    sbsStereoActive: Boolean,
    oskController: ConsoleOskController?,
    containerRequester: FocusRequester,
    onValueChange: (String) -> Unit,
    onImeAction: (() -> Unit)?,
    onRequestEdit: (String?) -> Unit,
    onEditModeChange: (TextFieldEditMode) -> Unit,
) {
    val inputModeManager = LocalInputModeManager.current
    var wasOskEditing by remember(fieldKey) { mutableStateOf(false) }
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnImeAction by rememberUpdatedState(onImeAction)
    val latestOnRequestEdit by rememberUpdatedState(onRequestEdit)
    val buildRequest: () -> ConsoleOskRequest = {
        ConsoleOskRequest(
            fieldKey = fieldKey,
            initialValue = draft.text,
            currentText = { draft.text },
            isTypedInto = { draft.isTypedInto },
            onKeyboardChange = { draft.keyboard = it },
            label = label,
            isSecret = isSecret,
            allowSystemImeSwitch = !sbsStereoActive,
            onValueChange = { latestOnValueChange(it) },
            onSubmit = {
                onEditModeChange(TextFieldEditMode.NONE)
                oskController?.close(fieldKey)
                latestOnRequestEdit(null)
                latestOnImeAction?.invoke()
            },
            onSwitchToSystemIme = {
                oskController?.close(fieldKey)
                onEditModeChange(TextFieldEditMode.SYSTEM_IME)
            },
            onCancel = {
                onEditModeChange(TextFieldEditMode.NONE)
                oskController?.close(fieldKey)
                latestOnRequestEdit(null)
            },
        )
    }

    LaunchedEffect(useGamepadOsk) {
        if (useGamepadOsk) {
            wasOskEditing = true
        } else if (wasOskEditing) {
            wasOskEditing = false
            if (isExitingToNone) {
                withFrameNanos { }
                acquireFocusWithRetry(containerRequester, inputModeManager)
            }
        }
    }
    LaunchedEffect(useGamepadOsk, insideDialogWindow, oskController) {
        if (useGamepadOsk && !insideDialogWindow && oskController != null) {
            oskController.open(buildRequest())
        } else {
            oskController?.close(fieldKey)
        }
    }
    DisposableEffect(fieldKey, oskController) {
        onDispose { oskController?.close(fieldKey) }
    }
    if (useGamepadOsk && (insideDialogWindow || oskController == null)) {
        val dialogRequest = remember(fieldKey) { buildRequest() }
        ConsoleOskDialogHost(request = dialogRequest)
    }
}

@Composable
@Suppress("LongParameterList")
private fun ConsoleTextFieldInputBox(
    fieldKey: String,
    draft: TextFieldDraft,
    onType: (String) -> Unit,
    onFieldChange: (TextFieldValue) -> Unit,
    label: String?,
    placeholder: String?,
    leadingIcon: (@Composable () -> Unit)?,
    trailingIcon: (@Composable () -> Unit)?,
    singleLine: Boolean,
    isSecret: Boolean,
    imeAction: ImeAction,
    onImeAction: (() -> Unit)?,
    isEditing: Boolean,
    useSystemIme: Boolean,
    overlayMounted: Boolean,
    textFieldCanFocus: Boolean,
    containerFocused: Boolean,
    containerInteraction: MutableInteractionSource,
    containerRequester: FocusRequester,
    textFieldRequester: FocusRequester,
    onRequestEdit: (String?) -> Unit,
    onPendingExitDirection: (FocusDirection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    // Shown only at the user's request, and hidden again once editing ends.
    var isRevealed by remember(fieldKey, useSystemIme) { mutableStateOf(false) }
    val revealButton: @Composable () -> Unit = {
        IconButton(onClick = { isRevealed = !isRevealed }) {
            Icon(
                imageVector = if (isRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = stringResource(if (isRevealed) R.string.ui_hide_text else R.string.ui_show_text),
            )
        }
    }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(RowCornerRadius))
                .consoleFocusRing(
                    isFocused = containerFocused || isEditing,
                    cornerRadius = RowCornerRadius,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ),
    ) {
        OutlinedTextField(
            value = draft.content,
            onValueChange = onFieldChange,
            label = label?.let { { Text(it) } },
            placeholder =
                placeholder?.let { { Text(it) } }
                    ?: if (containerFocused && !isEditing) ({ Text(stringResource(R.string.ui_press_a_to_type)) }) else null,
            leadingIcon = leadingIcon,
            trailingIcon = if (isSecret && useSystemIme) revealButton else trailingIcon,
            visualTransformation = if (isSecret && !isRevealed) PasswordVisualTransformation() else VisualTransformation.None,
            singleLine = singleLine,
            readOnly = !useSystemIme,
            shape = RoundedCornerShape(RowCornerRadius),
            keyboardOptions =
                KeyboardOptions(
                    keyboardType = if (isSecret) KeyboardType.Password else KeyboardType.Unspecified,
                    imeAction = imeAction,
                ),
            keyboardActions =
                KeyboardActions(
                    onDone = {
                        onRequestEdit(null)
                        onImeAction?.invoke()
                    },
                    onSearch = {
                        onRequestEdit(null)
                        onImeAction?.invoke()
                    },
                ),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .focusRequester(textFieldRequester)
                    .blockFocusEntry(!textFieldCanFocus)
                    .onPreviewKeyEvent { keyEvent ->
                        handleConsoleTextFieldPreviewKey(
                            native = keyEvent.nativeKeyEvent,
                            singleLine = singleLine,
                            isEditing = useSystemIme,
                            focusManager = focusManager,
                            onRequestEdit = onRequestEdit,
                            onPendingExitDirection = onPendingExitDirection,
                        )
                    },
        )
        if (overlayMounted) {
            ConsoleTextFieldOverlay(
                fieldKey = fieldKey,
                draft = draft,
                label = label ?: placeholder,
                isSecret = isSecret,
                isEditing = isEditing,
                overlayMounted = overlayMounted,
                containerInteraction = containerInteraction,
                containerRequester = containerRequester,
                onValueChange = onType,
                onRequestEdit = onRequestEdit,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
private fun ConsoleTextFieldFocusEffect(
    isEditing: Boolean,
    wasEditing: Boolean,
    pendingExitFocusDirection: FocusDirection?,
    textFieldRequester: FocusRequester,
    containerRequester: FocusRequester,
    onStateChange: (
        wasEditing: Boolean,
        overlayMounted: Boolean,
        textFieldCanFocus: Boolean,
        pendingExitFocusDirection: FocusDirection?,
    ) -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val inputModeManager = LocalInputModeManager.current
    val focusManager = LocalFocusManager.current
    if (isEditing) {
        DisposableEffect(Unit) {
            TypingFocus.onFieldOpened()
            onDispose { TypingFocus.onFieldClosed() }
        }
    }
    LaunchedEffect(isEditing) {
        if (isEditing) {
            onStateChange(true, true, true, null)
            acquireFocusWithRetry(textFieldRequester, inputModeManager)
            onStateChange(true, false, true, null)
            keyboardController?.show()
        } else if (wasEditing) {
            val exitDirection = pendingExitFocusDirection
            onStateChange(false, true, true, null)
            keyboardController?.hide()
            acquireFocusWithRetry(containerRequester, inputModeManager)
            onStateChange(false, true, false, null)
            if (exitDirection != null) {
                focusManager.moveFocus(exitDirection)
            }
        }
    }
}

private fun handleConsoleTextFieldPreviewKey(
    native: android.view.KeyEvent,
    singleLine: Boolean,
    isEditing: Boolean,
    focusManager: androidx.compose.ui.focus.FocusManager,
    onRequestEdit: (String?) -> Unit,
    onPendingExitDirection: (FocusDirection) -> Unit,
): Boolean {
    val verticalDir =
        resolveConsoleTextFieldVerticalFocusDirection(
            action = native.action,
            keyCode = native.keyCode,
            singleLine = singleLine,
        )
    return when {
        verticalDir != null -> {
            if (isEditing) {
                onPendingExitDirection(verticalDir)
                onRequestEdit(null)
            } else {
                focusManager.moveFocus(verticalDir)
            }
            true
        }
        isEditing && isExitEditKey(native) -> {
            onRequestEdit(null)
            true
        }
        else -> false
    }
}

@Composable
private fun ConsoleTextFieldOverlay(
    fieldKey: String,
    draft: TextFieldDraft,
    label: String?,
    isSecret: Boolean,
    isEditing: Boolean,
    overlayMounted: Boolean,
    containerInteraction: MutableInteractionSource,
    containerRequester: FocusRequester,
    onValueChange: (String) -> Unit,
    onRequestEdit: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val value = draft.text
    Box(
        modifier =
            modifier
                // This box covers the real text field, so it has to speak for it.
                .semantics {
                    contentDescription = describeTextField(label, value, isSecret)
                    editableText = AnnotatedString(if (isSecret) "•".repeat(value.length) else value)
                    if (isSecret) password()
                    setText {
                        onValueChange(it.text)
                        true
                    }
                }.focusProperties { canFocus = !isEditing || overlayMounted }
                .onPreviewKeyEvent { keyEvent ->
                    val ch = extractPrintableChar(keyEvent.nativeKeyEvent)
                    val keyboard = draft.keyboard
                    if (ch == null) {
                        false
                    } else if (isEditing && keyboard != null) {
                        keyboard(keyEvent.nativeKeyEvent)
                    } else {
                        // Also while the keyboard is still on its way: it starts with the text typed until then.
                        draft.isTypedInto = true
                        onValueChange(draft.text + ch)
                        if (!isEditing) onRequestEdit(fieldKey)
                        true
                    }
                }.consoleClickable(
                    cornerRadius = RowCornerRadius,
                    interactionSource = containerInteraction,
                    onClick = { if (!isEditing) onRequestEdit(fieldKey) },
                    focusRequester = containerRequester,
                ),
    )
}

internal fun describeTextField(
    label: String?,
    value: String,
    isSecret: Boolean,
): String {
    val shownValue = if (isSecret && value.isNotEmpty()) "hidden, ${value.length} characters" else value
    return listOf(label.orEmpty(), shownValue).filter { it.isNotBlank() }.joinToString(": ")
}

internal fun extractPrintableChar(native: KeyEvent): Char? {
    val isPrintableDown =
        native.action == KeyEvent.ACTION_DOWN &&
            native.unicodeChar != 0 &&
            !Character.isISOControl(native.unicodeChar)
    return if (isPrintableDown && !native.isCtrlPressed && !native.isAltPressed) {
        native.unicodeChar.toChar()
    } else {
        null
    }
}

internal fun resolveConsoleTextFieldVerticalFocusDirection(
    action: Int,
    keyCode: Int,
    singleLine: Boolean,
): FocusDirection? {
    if (!singleLine || action != KeyEvent.ACTION_DOWN) return null
    return when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> FocusDirection.Up
        KeyEvent.KEYCODE_DPAD_DOWN -> FocusDirection.Down
        else -> null
    }
}

private fun isExitEditKey(native: KeyEvent): Boolean = native.action == KeyEvent.ACTION_DOWN && native.keyCode == KeyEvent.KEYCODE_ESCAPE
