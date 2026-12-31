package dev.odindeck.launcher.ui.components

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * What the user sees while typing. The owner of the text may answer late, for example after filtering a large library,
 * and showing that older answer would swallow the letters typed since.
 */
internal class TextFieldDraft(
    initial: String,
) {
    var text by mutableStateOf(initial)
        private set

    /** Takes the keys that still reach the field once the on-screen keyboard is there. */
    var keyboard: ((KeyEvent) -> Boolean)? = null

    private val sent = mutableSetOf<String>()

    fun type(newText: String): String {
        text = newText
        sent += newText
        return newText
    }

    /** A value that was typed here is only a late answer. Anything else, such as a cleared search, counts at once. */
    fun onOwnerValue(value: String) {
        if (value !in sent) settle(value)
    }

    /** Editing has ended, so the owner has the last word. */
    fun settle(value: String) {
        text = value
        sent.clear()
    }
}

@Composable
internal fun rememberTextFieldDraft(
    fieldKey: String,
    value: String,
    isEditing: Boolean,
): TextFieldDraft {
    val draft = remember(fieldKey) { TextFieldDraft(value) }
    LaunchedEffect(draft, value) { draft.onOwnerValue(value) }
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
