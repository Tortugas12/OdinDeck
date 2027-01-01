package dev.odindeck.launcher.ui.components

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.odindeck.launcher.R
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.KeyDispatchHelper
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.topmostFocusClamp
import kotlinx.coroutines.flow.SharedFlow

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

internal enum class OskActionOutcome {
    HANDLED,
    SUBMIT,
    CANCEL,
}

@Immutable
data class ConsoleOskRequest(
    val fieldKey: String,
    val initialValue: String,
    val label: String?,
    val allowSystemImeSwitch: Boolean,
    val onValueChange: (String) -> Unit,
    val onSubmit: () -> Unit,
    val onSwitchToSystemIme: () -> Unit,
    val onCancel: () -> Unit,
    val sessionId: Long = 0L,
    val isSecret: Boolean = false,
    val currentText: () -> String = { initialValue },
    val isTypedInto: () -> Boolean = { false },
    val onKeyboardChange: (((KeyEvent) -> Boolean)?) -> Unit = {},
)

@Stable
class ConsoleOskController {
    private var nextSessionId: Long = 1L

    var activeRequest by mutableStateOf<ConsoleOskRequest?>(null)
        private set

    val isOpen: Boolean
        get() = activeRequest != null

    fun open(request: ConsoleOskRequest) {
        val current = activeRequest
        val sameSession = current != null && current.fieldKey == request.fieldKey
        val sessionId = if (sameSession) current.sessionId else nextSessionId++
        val preservedInitial = if (sameSession) current.initialValue else request.initialValue
        activeRequest = request.copy(initialValue = preservedInitial, sessionId = sessionId)
    }

    fun close(fieldKey: String? = null) {
        if (fieldKey == null || activeRequest?.fieldKey == fieldKey) {
            activeRequest = null
        }
    }

    fun dismissActive(): Boolean {
        val req = activeRequest ?: return false
        activeRequest = null
        req.onValueChange(req.initialValue)
        req.onCancel()
        return true
    }
}

val LocalConsoleOskController = staticCompositionLocalOf<ConsoleOskController?> { null }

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

internal fun applyOskGamepadAction(
    action: GamepadAction,
    state: OskState,
): Pair<OskState, OskActionOutcome> =
    when (action) {
        GamepadAction.QUICK_ACTIONS -> ConsoleOskReducer.backspace(state) to OskActionOutcome.HANDLED
        GamepadAction.FILTER_BAR -> ConsoleOskReducer.insertSpace(state) to OskActionOutcome.HANDLED
        GamepadAction.PREV_TAB -> ConsoleOskReducer.moveCursor(state, -1) to OskActionOutcome.HANDLED
        GamepadAction.NEXT_TAB -> ConsoleOskReducer.moveCursor(state, +1) to OskActionOutcome.HANDLED
        GamepadAction.PREV_SUB_TAB -> ConsoleOskReducer.toggleShift(state) to OskActionOutcome.HANDLED
        GamepadAction.NEXT_SUB_TAB -> ConsoleOskReducer.toggleMode(state) to OskActionOutcome.HANDLED
        GamepadAction.QUICK_MENU -> state to OskActionOutcome.SUBMIT
        GamepadAction.BACK -> state to OskActionOutcome.CANCEL
        else -> state to OskActionOutcome.HANDLED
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

/**
 * Host-level centered bottom-sheet OSK overlay rendered above all screens, filter popups, and drawers.
 * Matches [FilterPopupOverlay] glass styling and intercepts [gamepadActions] while open.
 */
@Composable
fun ConsoleOskOverlay(
    controller: ConsoleOskController,
    gamepadActions: SharedFlow<GamepadAction>,
    modifier: Modifier = Modifier,
) {
    val active = controller.activeRequest
    var retainedRequest by remember { mutableStateOf<ConsoleOskRequest?>(null) }
    if (active != null) retainedRequest = active
    val visible = active != null
    val request = active ?: retainedRequest

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(110)),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .sbsDepthPlane(SbsDepthPlane.OVERLAY_SCRIM)
                        .background(ConsoleGlassTokens.PopupScrimColor)
                        .pointerInput(controller) { detectTapGestures { controller.dismissActive() } }
                        .focusProperties { canFocus = false },
            )
        }
        AnimatedVisibility(
            visible = visible && request != null,
            enter =
                slideInVertically(
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
                    initialOffsetY = { it },
                ) + fadeIn(tween(150)),
            exit =
                slideOutVertically(
                    animationSpec = tween(140),
                    targetOffsetY = { it },
                ) + fadeOut(tween(110)),
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .displayCutoutPadding()
                    .sbsDepthPlane(SbsDepthPlane.OVERLAY)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .pointerInput(Unit) { detectTapGestures { } },
        ) {
            if (request != null) {
                Box(
                    contentAlignment = Alignment.BottomCenter,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ConsoleVirtualKeyboardSheet(
                        request = request,
                        isActive = visible,
                        gamepadActions = gamepadActions,
                    )
                }
            }
        }
    }
}

/**
 * Full-width bottom-anchored Dialog host used when [ConsoleTextField] is inside a 2D modal Dialog
 * window so the OSK renders on top of that dialog with full width and gamepad shortcut routing.
 */
@Composable
internal fun ConsoleOskDialogHost(request: ConsoleOskRequest) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val rootView = LocalView.current.rootView
    Dialog(
        onDismissRequest = request.onCancel,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        PrepareListItemsWhole()
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(ConsoleGlassTokens.PopupScrimColor)
                        .pointerInput(request.onCancel) { detectTapGestures { request.onCancel() } }
                        .focusProperties { canFocus = false },
            )
            Box(
                contentAlignment = Alignment.BottomCenter,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .displayCutoutPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .pointerInput(Unit) { detectTapGestures { } },
            ) {
                ConsoleVirtualKeyboardSheet(
                    request = request,
                    isActive = true,
                    gamepadActions = null,
                    dialogKeyInterceptor = { native, onAction ->
                        handleDialogOskKeyEvent(
                            native = native,
                            swapNintendoButtons = swapNintendo,
                            rootView = rootView,
                            onAction = onAction,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun ConsoleVirtualKeyboardSheet(
    request: ConsoleOskRequest,
    isActive: Boolean,
    gamepadActions: SharedFlow<GamepadAction>?,
    dialogKeyInterceptor: ((KeyEvent, (GamepadAction) -> Unit) -> Boolean)? = null,
    modifier: Modifier = Modifier,
) {
    val originalValue = remember(request.fieldKey, request.sessionId) { request.initialValue }
    var oskState by remember(request.fieldKey, request.sessionId) {
        // More can have been typed since the keyboard was asked for.
        mutableStateOf(OskState(text = request.currentText()))
    }
    val latestRequest by rememberUpdatedState(request)
    val firstKeyFocus = remember(request.fieldKey, request.sessionId) { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val inputModeManager = LocalInputModeManager.current
    var sheetHasFocus by remember(request.fieldKey, request.sessionId) { mutableStateOf(false) }
    val keyboard = remember(request.fieldKey, request.sessionId) { OskPhysicalKeyboard(request.isTypedInto()) }
    LaunchedEffect(isActive, request.fieldKey, request.sessionId, sheetHasFocus) {
        if (isActive && !sheetHasFocus) {
            focusManager.clearFocus(force = true)
            withFrameNanos { }
            acquireFocusWithRetry(firstKeyFocus, inputModeManager)
        }
    }

    fun commit(next: OskState) {
        val changed = next.text != oskState.text
        oskState = next
        if (changed) latestRequest.onValueChange(next.text)
    }

    fun cancelAndRevert() {
        if (oskState.text != originalValue) {
            latestRequest.onValueChange(originalValue)
        }
        latestRequest.onCancel()
    }

    fun dispatchOskAction(action: GamepadAction) {
        val (nextState, outcome) = applyOskGamepadAction(action, oskState)
        when (outcome) {
            OskActionOutcome.SUBMIT -> latestRequest.onSubmit()
            OskActionOutcome.CANCEL -> cancelAndRevert()
            OskActionOutcome.HANDLED -> commit(nextState)
        }
    }

    fun onPhysicalKey(native: KeyEvent): Boolean =
        keyboard.onKey(native, onSubmit = { latestRequest.onSubmit() }) {
            handleOskPhysicalKey(native = native, state = oskState, onCommit = ::commit, onCancel = ::cancelAndRevert)
        }

    UnfocusedKeyEffect(isActive, request.onKeyboardChange, ::onPhysicalKey)

    if (gamepadActions != null && isActive) {
        LaunchedEffect(gamepadActions, request.fieldKey, request.sessionId) {
            gamepadActions.collect { action -> dispatchOskAction(action) }
        }
    }

    val rows = remember(oskState.mode, oskState.shift) { ConsoleOskReducer.rowsFor(oskState.mode, oskState.shift) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = ConsoleGlassTokens.popupSurfaceColor(),
        border = BorderStroke(1.dp, ConsoleGlassTokens.elevatedBorderBrush()),
        tonalElevation = 8.dp,
        modifier =
            modifier
                .fillMaxWidth()
                .widthIn(max = 860.dp)
                .onFocusChanged { sheetHasFocus = it.hasFocus }
                .topmostFocusClamp(isActive)
                .onPreviewKeyEvent { ev ->
                    dialogKeyInterceptor?.invoke(ev.nativeKeyEvent, ::dispatchOskAction) == true || onPhysicalKey(ev.nativeKeyEvent)
                },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OskHeaderRow(
                isSecret = request.isSecret,
                label = request.label,
                oskState = oskState,
                allowSystemImeSwitch = request.allowSystemImeSwitch,
                onSwitchToSystemIme = { latestRequest.onSwitchToSystemIme() },
            )
            rows.forEachIndexed { rowIdx, keys ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                onSubmit = { latestRequest.onSubmit() },
                onCancel = ::cancelAndRevert,
            )
        }
    }
}

@Composable
private fun OskHeaderRow(
    label: String?,
    isSecret: Boolean,
    oskState: OskState,
    allowSystemImeSwitch: Boolean,
    onSwitchToSystemIme: () -> Unit,
) {
    var isRevealed by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!label.isNullOrBlank()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = ConsoleGlassTokens.primaryAccent(),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val pos = oskState.cursor.coerceIn(0, oskState.text.length)
            val shown = if (isSecret && !isRevealed) "•".repeat(oskState.text.length) else oskState.text
            val preview = shown.substring(0, pos) + "▏" + shown.substring(pos)
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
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
        if (isSecret) {
            ConsoleTextButton(onClick = { isRevealed = !isRevealed }) {
                Text(stringResource(if (isRevealed) R.string.ui_hide else R.string.ui_show), maxLines = 1, softWrap = false)
            }
        }
        if (allowSystemImeSwitch) {
            ConsoleTextButton(onClick = onSwitchToSystemIme) {
                Text(stringResource(R.string.ui_touch_keyboard), maxLines = 1, softWrap = false)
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
    onCancel: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        OskKeyButton(
            label = if (oskState.shift) "SHIFT ●" else stringResource(R.string.ui_shift_l2),
            active = oskState.shift,
            onClick = onToggleShift,
            modifier = Modifier.weight(1.25f),
        )
        OskKeyButton(
            label = if (oskState.mode == OskMode.QWERTY) "!#@ (R2)" else "ABC (R2)",
            active = oskState.mode == OskMode.SYMBOLS,
            onClick = onToggleMode,
            modifier = Modifier.weight(1.15f),
        )
        OskKeyButton(
            label = stringResource(R.string.ui_space_y),
            onClick = onSpace,
            modifier = Modifier.weight(2.0f),
        )
        OskKeyButton(
            label = "⌫ (X)",
            onClick = onBackspace,
            modifier = Modifier.weight(1.15f),
        )
        OskKeyButton(
            label = stringResource(R.string.ui_clear),
            onClick = onClear,
            modifier = Modifier.weight(0.95f),
        )
        ConsoleButton(
            onClick = onSubmit,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier.weight(1.25f).height(48.dp),
        ) {
            Text(stringResource(R.string.ui_done), maxLines = 1, softWrap = false)
        }
        ConsoleOutlinedButton(
            onClick = onCancel,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier.weight(1.25f).height(48.dp),
        ) {
            Text(stringResource(R.string.ui_cancel), maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun OskKeyButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val baseMod = if (focusRequester != null) modifier.focusRequester(focusRequester) else modifier
    val containerColor =
        when {
            focused -> MaterialTheme.colorScheme.primaryContainer
            active -> ConsoleGlassTokens.primaryAccent().copy(alpha = 0.22f)
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        }
    val border =
        when {
            focused -> BorderStroke(2.5.dp, consoleFocusGradientBrush())
            active -> BorderStroke(1.2.dp, ConsoleGlassTokens.primaryAccent().copy(alpha = 0.7f))
            else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = border,
        modifier = baseMod.height(48.dp).onFocusChanged { focused = it.isFocused },
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Someone typing on a real keyboard expects Enter to finish, not to press the highlighted on-screen key. */
private class OskPhysicalKeyboard(
    private var isTyping: Boolean = false,
) {
    fun onKey(
        native: KeyEvent,
        onSubmit: () -> Unit,
        orElse: () -> Boolean,
    ): Boolean {
        val isDown = native.action == KeyEvent.ACTION_DOWN
        if (isTyping && native.keyCode in ENTER_KEYS) {
            if (isDown && native.repeatCount == 0) onSubmit()
            return true
        }
        if (isDown && native.keyCode == KeyEvent.KEYCODE_DEL) {
            // Android also sends this key in place of a gamepad button that nobody took.
            isTyping = isTyping || (native.flags and KeyEvent.FLAG_FALLBACK) == 0
        } else if (isDown && !KeyEvent.isModifierKey(native.keyCode)) {
            isTyping = extractPrintableChar(native) != null
        }
        return orElse()
    }
}

private val ENTER_KEYS = setOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)

/**
 * Also hears letters that nothing on screen took. The screen behind can grab the focus for a moment,
 * for example when its search results change, and the letters typed just then would be lost.
 */
@Composable
private fun UnfocusedKeyEffect(
    isActive: Boolean,
    onKeyboardChange: (((KeyEvent) -> Boolean)?) -> Unit,
    onKey: (KeyEvent) -> Boolean,
) {
    val view = LocalView.current
    val latest by rememberUpdatedState(onKey)
    DisposableEffect(view, isActive) {
        if (!isActive) return@DisposableEffect onDispose { }
        val listener =
            android.view.View.OnUnhandledKeyEventListener { _, event ->
                (extractPrintableChar(event) != null || event.keyCode == KeyEvent.KEYCODE_DEL) && latest(event)
            }
        view.addOnUnhandledKeyEventListener(listener)
        onKeyboardChange { latest(it) }
        onDispose {
            view.removeOnUnhandledKeyEventListener(listener)
            onKeyboardChange(null)
        }
    }
}

private fun handleDialogOskKeyEvent(
    native: KeyEvent,
    swapNintendoButtons: Boolean,
    rootView: android.view.View,
    onAction: (GamepadAction) -> Unit,
): Boolean =
    when (
        val decision =
            KeyDispatchHelper.decide(
                keyCode = native.keyCode,
                action = native.action,
                repeatCount = native.repeatCount,
                swapNintendoButtons = swapNintendoButtons,
            )
    ) {
        is KeyDispatchDecision.RemapToDpadCenter -> {
            val remapped = KeyDispatchHelper.buildRemappedDpadCenterEvent(native)
            rootView.dispatchKeyEvent(remapped)
            true
        }
        is KeyDispatchDecision.EmitAndConsume -> {
            if (decision.shouldEmit) onAction(decision.action)
            true
        }
        is KeyDispatchDecision.PassThrough -> false
    }

private fun handleOskPhysicalKey(
    native: KeyEvent,
    state: OskState,
    onCommit: (OskState) -> Unit,
    onCancel: () -> Unit,
): Boolean {
    if (native.action != KeyEvent.ACTION_DOWN) return false
    return when (native.keyCode) {
        KeyEvent.KEYCODE_DEL -> {
            onCommit(ConsoleOskReducer.backspace(state))
            true
        }
        KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK -> {
            onCancel()
            true
        }
        else -> {
            val typed = extractPrintableChar(native) ?: return false
            onCommit(ConsoleOskReducer.insertText(state, typed.toString()))
            true
        }
    }
}
