package dev.odindeck.launcher.ui.input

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
import androidx.compose.ui.focus.FocusRequester
import dev.odindeck.launcher.ui.systems.SystemIconPack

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

internal fun shouldRequestInitialFocus(
    alreadyAcquired: Boolean,
    enabled: Boolean,
): Boolean = enabled && !alreadyAcquired

internal fun shouldRequestFocusForEpoch(
    acquiredForEpoch: Int,
    currentEpoch: Int,
    enabled: Boolean,
): Boolean = enabled && acquiredForEpoch != currentEpoch

/**
 * Increments a monotonic epoch whenever [hasOverlayOpen] transitions from `true` back to `false`,
 * signaling mounted main-stage screens to restore gamepad focus cleanly after drawers/dialogs close.
 */
@Composable
fun rememberStageFocusRestoreEpoch(hasOverlayOpen: Boolean): Int {
    var epoch by remember { mutableIntStateOf(0) }
    var wasOpen by remember { mutableStateOf(hasOverlayOpen) }
    LaunchedEffect(hasOverlayOpen) {
        if (wasOpen && !hasOverlayOpen) {
            epoch += 1
        }
        wasOpen = hasOverlayOpen
    }
    return epoch
}

/**
 * Epoch-aware one-shot focus acquisition:
 * - Acquires focus once per `(key, restoreEpoch)` pair; later unrelated state updates never steal focus.
 * - Retries up to 3 frames if a lazy item has not attached its [FocusRequester] yet, and only marks
 *   the epoch acquired when `requestFocus()` actually succeeds.
 * - When [restoreWithStageEpoch] is `true`, closing any drawer or blocking dialog increments
 *   [LocalStageFocusRestoreEpoch] and cleanly hands focus back to the active screen.
 */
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
    var acquiredForEpoch by remember(key) { mutableIntStateOf(-1) }
    LaunchedEffect(key, enabled, effectiveEpoch) {
        if (!shouldRequestFocusForEpoch(acquiredForEpoch, effectiveEpoch, enabled)) return@LaunchedEffect
        repeat(MAX_FOCUS_ATTACH_RETRIES) {
            withFrameNanos { }
            val acquired = runCatching { focusRequester.requestFocus() }.isSuccess
            if (acquired) {
                acquiredForEpoch = effectiveEpoch
                return@LaunchedEffect
            }
        }
    }
}

private const val MAX_FOCUS_ATTACH_RETRIES = 3
