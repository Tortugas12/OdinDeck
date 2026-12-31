package dev.odindeck.launcher.ui.input

import android.view.KeyEvent
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import dev.odindeck.launcher.ui.systems.SystemIconPack
import kotlin.math.abs

data class FocusMemoryEntry(
    val lastFocusedItemId: String? = null,
    val firstVisibleItemIndex: Int = 0,
    val firstVisibleItemScrollOffset: Int = 0,
)

/**
 * Per-screen focus and scroll memory so pressing Back restores the exact previously focused item
 * and scroll offset, while first-time entry cleanly focuses index 0.
 */
class FocusMemoryStore {
    private val entries = mutableMapOf<String, FocusMemoryEntry>()

    fun recordFocus(
        screenKey: String,
        itemId: String,
    ) {
        val current = entries[screenKey] ?: FocusMemoryEntry()
        entries[screenKey] = current.copy(lastFocusedItemId = itemId)
    }

    fun recordScroll(
        screenKey: String,
        index: Int,
        offset: Int,
    ) {
        val current = entries[screenKey] ?: FocusMemoryEntry()
        entries[screenKey] =
            current.copy(
                firstVisibleItemIndex = index.coerceAtLeast(0),
                firstVisibleItemScrollOffset = offset.coerceAtLeast(0),
            )
    }

    fun get(screenKey: String): FocusMemoryEntry? = entries[screenKey]

    fun lastFocusedId(screenKey: String): String? = entries[screenKey]?.lastFocusedItemId

    fun resolveTargetIndex(
        screenKey: String,
        itemIds: List<String>,
    ): Int {
        if (itemIds.isEmpty()) return -1
        val savedId = lastFocusedId(screenKey) ?: return 0
        val idx = itemIds.indexOf(savedId)
        return if (idx >= 0) idx else 0
    }

    fun clear(screenKey: String) {
        entries.remove(screenKey)
    }
}

val LocalFocusMemoryStore = staticCompositionLocalOf { FocusMemoryStore() }
val LocalSwapNintendoButtons = compositionLocalOf { false }
val LocalShowSystemBadgeOnTiles = compositionLocalOf { true }
val LocalSystemIconPack = compositionLocalOf { SystemIconPack.SILHOUETTE }
val LocalStageFocusRestoreEpoch = compositionLocalOf { 0 }
val LocalOverlayFocusRecoveryEpoch = compositionLocalOf { 0 }
val LocalExternalPresentationHost = compositionLocalOf { false }

internal fun shouldRequestInitialFocus(
    alreadyAcquired: Boolean,
    enabled: Boolean,
): Boolean = enabled && !alreadyAcquired

internal fun shouldRequestFocusForEpoch(
    acquiredForEpoch: Int,
    currentEpoch: Int,
    enabled: Boolean,
): Boolean = enabled && acquiredForEpoch != currentEpoch

internal fun shouldAttemptFocusAcquire(
    acquiredForEpoch: Int,
    currentEpoch: Int,
    enabled: Boolean,
    isWindowFocused: Boolean,
): Boolean = isWindowFocused && shouldRequestFocusForEpoch(acquiredForEpoch, currentEpoch, enabled)

internal fun shouldTriggerStageFocusRecovery(
    hasOverlayOpen: Boolean,
    mainStageHasFocus: Boolean,
    isInGameOnExternalDisplay: Boolean,
): Boolean = !hasOverlayOpen && !mainStageHasFocus && !isInGameOnExternalDisplay

internal fun shouldTriggerOverlayFocusRecovery(
    hasOverlayOpen: Boolean,
    isInGameOnExternalDisplay: Boolean,
    hasFilterBarOpen: Boolean = false,
    hasDetailSheetOpen: Boolean = false,
): Boolean = (hasOverlayOpen || hasFilterBarOpen || hasDetailSheetOpen) && !isInGameOnExternalDisplay

internal fun shouldRecoverOverlayFocus(
    isVisible: Boolean,
    isActiveLayer: Boolean,
    recoveryEpoch: Int,
    layerHasFocus: Boolean,
): Boolean = isVisible && isActiveLayer && recoveryEpoch > 0 && !layerHasFocus

internal fun Modifier.topmostFocusClamp(enabled: Boolean = true): Modifier =
    this
        .focusProperties {
            onExit = {
                if (enabled) {
                    cancelFocusChange()
                }
            }
        }.focusGroup()

internal fun Modifier.blockFocusEntry(blocked: Boolean): Modifier =
    if (!blocked) {
        this
    } else {
        this
            .focusProperties {
                canFocus = false
                onEnter = { cancelFocusChange() }
            }.focusGroup()
    }

internal fun isDirectionalNavigationKey(keyCode: Int): Boolean =
    keyCode == KeyEvent.KEYCODE_DPAD_UP ||
        keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
        keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
        keyCode == KeyEvent.KEYCODE_DPAD_RIGHT

internal fun isAnalogStickDeflected(
    axisX: Float,
    axisY: Float,
    hatX: Float,
    hatY: Float,
    threshold: Float = ANALOG_RECOVERY_THRESHOLD,
): Boolean =
    abs(axisX) >= threshold ||
        abs(axisY) >= threshold ||
        abs(hatX) >= threshold ||
        abs(hatY) >= threshold

@OptIn(ExperimentalComposeUiApi::class)
internal suspend fun acquireFocusWithRetry(
    focusRequester: FocusRequester,
    inputModeManager: InputModeManager,
    maxAttempts: Int = MAX_FOCUS_ATTACH_RETRIES,
    isWindowFocused: () -> Boolean = { true },
): Boolean {
    repeat(maxAttempts) {
        if (!isWindowFocused()) return false
        withFrameNanos { }
        if (!isWindowFocused()) return false
        runCatching { inputModeManager.requestInputMode(InputMode.Keyboard) }
        val acquired = runCatching { focusRequester.requestFocus() }.getOrDefault(false)
        if (acquired) return true
    }
    return false
}

/**
 * Increments a monotonic epoch whenever [hasOverlayOpen] transitions from `true` back to `false`
 * or when [recoveryCount] increments (cold-start window focus, D-pad recovery after touch).
 */
@Composable
fun rememberStageFocusRestoreEpoch(
    hasOverlayOpen: Boolean,
    recoveryCount: Int = 0,
): Int {
    var overlayEpoch by remember { mutableIntStateOf(0) }
    var wasOpen by remember { mutableStateOf(hasOverlayOpen) }
    LaunchedEffect(hasOverlayOpen) {
        if (wasOpen && !hasOverlayOpen) {
            overlayEpoch += 1
        }
        wasOpen = hasOverlayOpen
    }
    return overlayEpoch + recoveryCount
}

/**
 * Whether the user is typing with the system keyboard. Whatever appears meanwhile, such as a card that says that a
 * search has no results, has to wait for its initial focus: taking it now would close the keyboard mid-word.
 */
object TypingFocus {
    private var fields by mutableIntStateOf(0)

    val isTyping: Boolean get() = fields > 0

    fun onFieldOpened() {
        fields++
    }

    fun onFieldClosed() {
        fields--
    }
}

/**
 * Epoch-aware one-shot focus acquisition:
 * - Waits until the host window actually has focus (`LocalWindowInfo.current.isWindowFocused`).
 * - Requests `InputMode.Keyboard` so cold-start Android Touch Mode does not reject button focus.
 * - Retries up to 6 frames if a lazy item has not attached its [FocusRequester] yet, and only marks
 *   the epoch acquired when `requestFocus()` succeeds (checking Boolean return if present).
 */
val LocalPagerPageActive = compositionLocalOf { true }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun RequestInitialFocus(
    focusRequester: FocusRequester,
    key: Any? = Unit,
    enabled: Boolean = true,
    restoreWithStageEpoch: Boolean = true,
    extraRestoreEpoch: Int = 0,
) {
    val stageEpoch = if (restoreWithStageEpoch) LocalStageFocusRestoreEpoch.current else 0
    val effectiveEpoch = stageEpoch * 1024 + extraRestoreEpoch
    val windowInfo = LocalWindowInfo.current
    val isExternalPresentation = LocalExternalPresentationHost.current
    val isPagerPageActive = LocalPagerPageActive.current
    val effectiveWindowFocused = windowInfo.isWindowFocused || isExternalPresentation
    val effectiveEnabled = enabled && isPagerPageActive && !TypingFocus.isTyping
    val inputModeManager = LocalInputModeManager.current
    var acquiredForEpoch by remember(key) { mutableIntStateOf(-1) }
    LaunchedEffect(key, effectiveEnabled, effectiveEpoch, effectiveWindowFocused) {
        if (!shouldAttemptFocusAcquire(acquiredForEpoch, effectiveEpoch, effectiveEnabled, effectiveWindowFocused)) {
            return@LaunchedEffect
        }
        if (acquireFocusWithRetry(
                focusRequester = focusRequester,
                inputModeManager = inputModeManager,
                isWindowFocused = { windowInfo.isWindowFocused || isExternalPresentation },
            )
        ) {
            acquiredForEpoch = effectiveEpoch
        }
    }
}

private val BLOCKED_MAIN_STAGE_GAMEPAD_KEYS =
    setOf(
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_SPACE,
        KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_BUTTON_X,
        KeyEvent.KEYCODE_BUTTON_Y,
        KeyEvent.KEYCODE_BUTTON_START,
        KeyEvent.KEYCODE_BUTTON_L1,
        KeyEvent.KEYCODE_BUTTON_R1,
        KeyEvent.KEYCODE_BUTTON_L2,
        KeyEvent.KEYCODE_BUTTON_R2,
    )

internal fun shouldConsumeMainStageKeyEvent(
    hasModalOpen: Boolean,
    keyCode: Int,
): Boolean =
    hasModalOpen &&
        keyCode != KeyEvent.KEYCODE_BACK &&
        keyCode != KeyEvent.KEYCODE_BUTTON_B &&
        (isDirectionalNavigationKey(keyCode) || keyCode in BLOCKED_MAIN_STAGE_GAMEPAD_KEYS)

internal fun Modifier.mainStageFocusBarrier(
    hasModalOpen: Boolean,
    onMainStageFocusChanged: (Boolean) -> Unit,
): Modifier {
    val tracked = onFocusChanged { onMainStageFocusChanged(it.hasFocus) }
    return if (!hasModalOpen) {
        tracked
    } else {
        tracked
            .onPreviewKeyEvent { event ->
                shouldConsumeMainStageKeyEvent(hasModalOpen = true, keyCode = event.nativeKeyEvent.keyCode)
            }.focusProperties {
                canFocus = false
                onEnter = { cancelFocusChange() }
            }.focusGroup()
    }
}

private const val MAX_FOCUS_ATTACH_RETRIES = 6
private const val ANALOG_RECOVERY_THRESHOLD = 0.5f
