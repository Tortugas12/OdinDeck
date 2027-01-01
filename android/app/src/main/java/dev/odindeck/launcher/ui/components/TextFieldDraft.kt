package dev.odindeck.launcher.ui.components

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.delay

/**
 * What the user sees while typing. The owner of the text may answer late, for example after filtering a large library,
 * and showing that older answer would swallow the letters typed since.
 */
internal class TextFieldDraft(
    initial: String,
) {
    /** The text with its cursor. Text that did not come from the field itself leaves the cursor behind it. */
    var content by mutableStateOf(endingAt(initial))
        private set

    val text: String get() = content.text

    /** Takes the keys that still reach the field once the on-screen keyboard is there. */
    var keyboard: ((KeyEvent) -> Boolean)? = null

    /** This edit began with letters from a real keyboard, before any on-screen one was there. */
    var isTypedInto = false

    private val sent = mutableSetOf<String>()

    fun type(newText: String): String {
        content = endingAt(newText)
        sent += newText
        return newText
    }

    /** What the field reports: also moves of the cursor alone. Returns the new text, or null if it stayed the same. */
    fun type(
        newField: TextFieldValue,
        allowedText: (String) -> String,
    ): String? {
        val before = text
        val allowed = allowedText(newField.text)
        content = if (allowed == newField.text) newField else TextFieldValue(allowed, newField.selection)
        if (allowed == before) return null
        sent += allowed
        return allowed
    }

    /** The next edit goes on behind the text, wherever the last one ended. */
    fun onEditingEnded() {
        isTypedInto = false
        content = endingAt(text)
    }

    /** A value that was typed here is only a late answer. Anything else, such as a cleared search, counts at once. */
    fun onOwnerValue(value: String) {
        if (value !in sent) settle(value)
    }

    /** Editing has ended, so the owner has the last word. */
    fun settle(value: String) {
        if (value != text) {
            content = if (content.selection.max < text.length) TextFieldValue(value, content.selection) else endingAt(value)
        }
        sent.clear()
    }

    private fun endingAt(text: String) = TextFieldValue(text, TextRange(text.length))
}

@Composable
internal fun rememberTextFieldDraft(
    fieldKey: String,
    value: String,
    isEditing: Boolean,
): TextFieldDraft {
    val draft = remember(fieldKey) { TextFieldDraft(value) }
    LaunchedEffect(draft, value) { draft.onOwnerValue(value) }
    LaunchedEffect(draft, isEditing) { if (!isEditing) draft.onEditingEnded() }
    // Not while typing: an owner that needs a second to answer would bring back its older text.
    LaunchedEffect(draft, value, draft.text, isEditing) {
        if (!isEditing && draft.text != value) {
            delay(SETTLE_MS)
            draft.settle(value)
        }
    }
    return draft
}

private const val SETTLE_MS = 3_000L
