package dev.odindeck.launcher.ui.input

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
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

@Composable
fun RequestInitialFocus(
    focusRequester: FocusRequester,
    key: Any? = Unit,
    enabled: Boolean = true,
) {
    LaunchedEffect(key, enabled) {
        if (enabled) {
            withFrameNanos { }
            runCatching { focusRequester.requestFocus() }
        }
    }
}
