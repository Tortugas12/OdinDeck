package dev.odindeck.launcher.ui.components

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.topmostFocusClamp

enum class OskMode {
    QWERTY,
    SYMBOLS,
}

@Immutable
data class OskState(
    val text: String = "",
    val cursor: Int = text.length,
    val shift: Boolean = false,
    val mode: OskMode = OskMode.QWERTY,
)

object ConsoleOskReducer {
    private val qwertyLower: List<List<String>> =
        listOf(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "-"),
            listOf("z", "x", "c", "v", "b", "n", "m", ".", "/", ":"),
        )

    private val symbolsRows: List<List<String>> =
        listOf(
            listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")"),
            listOf("_", "+", "=", "{", "}", "[", "]", "|", "\\", "~"),
            listOf(";", "'", "\"", ",", "<", ">", "?", "`", ":", "/"),
            listOf("http://", "https://", ".com", ".local", ":8096", ":5055"),
        )

    fun rowsFor(
        mode: OskMode,
        shift: Boolean,
    ): List<List<String>> =
        when (mode) {
            OskMode.SYMBOLS -> symbolsRows
            OskMode.QWERTY ->
                if (shift) {
                    qwertyLower.map { row -> row.map { it.uppercase() } }
                } else {
                    qwertyLower
                }
        }

    fun insertText(
        state: OskState,
        insertion: String,
    ): OskState {
        val pos = state.cursor.coerceIn(0, state.text.length)
        val updated = state.text.substring(0, pos) + insertion + state.text.substring(pos)
        return state.copy(
            text = updated,
            cursor = pos + insertion.length,
            shift = false,
        )
    }

    fun backspace(state: OskState): OskState {
        val pos = state.cursor.coerceIn(0, state.text.length)
        if (pos <= 0) return state
        val updated = state.text.substring(0, pos - 1) + state.text.substring(pos)
        return state.copy(text = updated, cursor = pos - 1)
    }

    fun insertSpace(state: OskState): OskState = insertText(state, " ")

    fun moveCursor(
        state: OskState,
        delta: Int,
    ): OskState = state.copy(cursor = (state.cursor + delta).coerceIn(0, state.text.length))

    fun toggleShift(state: OskState): OskState = state.copy(shift = !state.shift)

    fun toggleMode(state: OskState): OskState =
        state.copy(
            mode = if (state.mode == OskMode.QWERTY) OskMode.SYMBOLS else OskMode.QWERTY,
            shift = false,
        )

    fun clear(state: OskState): OskState = state.copy(text = "", cursor = 0)
}

/**
 * Smart auto-mode policy:
 * - Always use the Compose Gamepad OSK in XR 3D SBS mode (Android IME cannot render in stereo).
 * - Automatically use Gamepad OSK when entering a text field in non-touch (controller/D-pad) mode.
 * - Use Android IME by default when tapped by finger in 2D touch mode (with a one-tap switch pill).
 */
fun shouldAutoOpenGamepadOsk(
    sbsStereoActive: Boolean,
    isTouchMode: Boolean,
): Boolean = sbsStereoActive || !isTouchMode

@Composable
fun ConsoleVirtualKeyboardDialog(
    initialValue: String,
    label: String?,
    allowSystemImeSwitch: Boolean,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onSwitchToSystemIme: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var oskState by remember(initialValue) { mutableStateOf(OskState(text = initialValue, cursor = initialValue.length)) }
    val firstKeyFocus = remember { FocusRequester() }
    RequestInitialFocus(focusRequester = firstKeyFocus, key = "console_osk_first_key")

    fun commit(next: OskState) {
        oskState = next
        if (next.text != initialValue) onValueChange(next.text)
    }

    val rows = remember(oskState.mode, oskState.shift) { ConsoleOskReducer.rowsFor(oskState.mode, oskState.shift) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
        tonalElevation = 8.dp,
        modifier =
            modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp)
                .topmostFocusClamp(true)
                .onPreviewKeyEvent { ev ->
                    handleOskGamepadShortcut(
                        native = ev.nativeKeyEvent,
                        state = oskState,
                        onCommit = ::commit,
                        onSubmit = onSubmit,
                        onDismiss = onDismiss,
                    )
                },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OskHeaderRow(
                label = label,
                oskState = oskState,
                allowSystemImeSwitch = allowSystemImeSwitch,
                onSwitchToSystemIme = onSwitchToSystemIme,
            )
            rows.forEachIndexed { rowIdx, keys ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    keys.forEachIndexed { colIdx, keyLabel ->
                        OskKeyButton(
                            label = keyLabel,
                            focusRequester = if (rowIdx == 1 && colIdx == 0) firstKeyFocus else null,
                            onClick = { commit(ConsoleOskReducer.insertText(oskState, keyLabel)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            OskActionBar(
                oskState = oskState,
                onToggleShift = { oskState = ConsoleOskReducer.toggleShift(oskState) },
                onToggleMode = { oskState = ConsoleOskReducer.toggleMode(oskState) },
                onSpace = { commit(ConsoleOskReducer.insertSpace(oskState)) },
                onBackspace = { commit(ConsoleOskReducer.backspace(oskState)) },
                onClear = { commit(ConsoleOskReducer.clear(oskState)) },
                onSubmit = onSubmit,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun OskHeaderRow(
    label: String?,
    oskState: OskState,
    allowSystemImeSwitch: Boolean,
    onSwitchToSystemIme: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (!label.isNullOrBlank()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
            }
            val pos = oskState.cursor.coerceIn(0, oskState.text.length)
            val preview = oskState.text.substring(0, pos) + "▏" + oskState.text.substring(pos)
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (allowSystemImeSwitch) {
            ConsoleTextButton(onClick = onSwitchToSystemIme) {
                Text("Touch Keyboard")
            }
        }
    }
}

@Composable
private fun OskActionBar(
    oskState: OskState,
    onToggleShift: () -> Unit,
    onToggleMode: () -> Unit,
    onSpace: () -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        OskKeyButton(
            label = if (oskState.shift) "SHIFT ●" else "Shift",
            onClick = onToggleShift,
            modifier = Modifier.weight(1.2f),
        )
        OskKeyButton(
            label = if (oskState.mode == OskMode.QWERTY) "!#@" else "ABC",
            onClick = onToggleMode,
            modifier = Modifier.weight(1.0f),
        )
        OskKeyButton(
            label = "Space (Y)",
            onClick = onSpace,
            modifier = Modifier.weight(2.0f),
        )
        OskKeyButton(
            label = "⌫ (X)",
            onClick = onBackspace,
            modifier = Modifier.weight(1.2f),
        )
        OskKeyButton(
            label = "Clear",
            onClick = onClear,
            modifier = Modifier.weight(1.0f),
        )
        ConsoleButton(
            onClick = onSubmit,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.weight(1.4f).height(38.dp),
        ) {
            Text("Done", maxLines = 1)
        }
        ConsoleOutlinedButton(
            onClick = onDismiss,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier.weight(1.1f).height(38.dp),
        ) {
            Text("Cancel", maxLines = 1)
        }
    }
}

@Composable
private fun OskKeyButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val baseMod = if (focusRequester != null) modifier.focusRequester(focusRequester) else modifier
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (focused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        border =
            if (focused) {
                BorderStroke(2.5.dp, consoleFocusGradientBrush())
            } else {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            },
        modifier = baseMod.height(38.dp).onFocusChanged { focused = it.isFocused },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun handleOskGamepadShortcut(
    native: KeyEvent,
    state: OskState,
    onCommit: (OskState) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
): Boolean {
    if (native.action != KeyEvent.ACTION_DOWN) return false
    return when (native.keyCode) {
        KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_DEL -> {
            onCommit(ConsoleOskReducer.backspace(state))
            true
        }
        KeyEvent.KEYCODE_BUTTON_Y -> {
            onCommit(ConsoleOskReducer.insertSpace(state))
            true
        }
        KeyEvent.KEYCODE_BUTTON_L1 -> {
            onCommit(ConsoleOskReducer.moveCursor(state, -1))
            true
        }
        KeyEvent.KEYCODE_BUTTON_R1 -> {
            onCommit(ConsoleOskReducer.moveCursor(state, +1))
            true
        }
        KeyEvent.KEYCODE_BUTTON_START -> {
            onSubmit()
            true
        }
        KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK -> {
            onDismiss()
            true
        }
        else -> false
    }
}
