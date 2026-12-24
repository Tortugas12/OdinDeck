package dev.odindeck.launcher.ui.xr

import androidx.compose.runtime.Immutable
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameCollection
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import kotlin.math.abs

@Immutable
enum class XrHomeCategory(
    val label: String,
) {
    RECENT("Recent"),
    FAVORITES("Favorites"),
    PLATFORMS("Platforms"),
    COLLECTIONS("Collections"),
}

@Immutable
data class XrCarouselCardPose(
    val scale: Float,
    val rotationYDeg: Float,
    val alpha: Float,
    val depthPlane: SbsDepthPlane,
)

@Immutable
sealed interface XrCarouselItem {
    val stableKey: String
    val title: String
    val subtitle: String

    @Immutable
    data class Game(
        val game: GameItem,
    ) : XrCarouselItem {
        override val stableKey: String = "game:${game.id}"
        override val title: String = game.title
        override val subtitle: String = game.platformSlug.uppercase()
    }

    @Immutable
    data class Platform(
        val platform: PlatformItem,
    ) : XrCarouselItem {
        override val stableKey: String = "platform:${platform.id}"
        override val title: String = platform.name
        override val subtitle: String = "${platform.romCount} games"
    }

    @Immutable
    data class Collection(
        val id: String,
        val name: String,
        val count: Int,
        val coverUrl: String? = null,
    ) : XrCarouselItem {
        override val stableKey: String = "collection:$id"
        override val title: String = name
        override val subtitle: String = "$count items"
    }
}

@Immutable
data class XrSpatialCarouselState(
    val items: List<XrCarouselItem>,
    val focusedIndex: Int,
    val homeCategory: XrHomeCategory? = null,
    val heroUrl: String? = null,
    val emptyTitle: String = "No games here yet",
    val emptyActionLabel: String = "Open Settings",
)

@Immutable
data class XrSpatialCarouselActions(
    val onFocusIndexChanged: (Int) -> Unit,
    val onSelectItem: (XrCarouselItem) -> Unit,
    val onQuickActionGame: (GameItem) -> Unit = {},
    val onSelectHomeCategory: (XrHomeCategory) -> Unit = {},
    val onEmptyAction: () -> Unit = {},
)

@Immutable
data class XrSpatialXmbAnchor(
    val title: String,
    val subtitle: String,
    val slug: String? = null,
    val customIconPath: String? = null,
)

data class XrSpatialXmbState(
    val anchor: XrSpatialXmbAnchor? = null,
    val games: List<GameItem>,
    val gridColumns: Int,
    val emptyTitle: String = "No games in this library",
    val emptyActionLabel: String = "Open Settings",
    val filter: FilterState = FilterState(),
    val collections: List<GameCollection> = emptyList(),
    val showFilterBar: Boolean = false,
    val activeFilterEditingFieldKey: String? = null,
    val isFilterBarActiveLayer: Boolean = true,
)

@Immutable
data class XrSpatialXmbActions(
    val onOpenGame: (GameItem) -> Unit,
    val onQuickActionGame: (GameItem) -> Unit,
    val onFocusedGameChanged: (GameItem?) -> Unit = {},
    val onBack: () -> Unit = {},
    val onEmptyAction: () -> Unit = {},
    val onToggleFilterBar: () -> Unit = {},
    val onFilterChange: (FilterState) -> Unit = {},
    val onManageCollections: (() -> Unit)? = null,
    val onFilterEditingFieldChange: ((String?) -> Unit)? = null,
)

internal data class SpatialXmbNavState(
    val filterFocused: Boolean = false,
    val itemIndex: Int = 0,
)

internal fun reconcileSpatialXmbNavForCatalogChange(
    nav: SpatialXmbNavState,
    wasEmpty: Boolean,
    itemCount: Int,
): SpatialXmbNavState =
    when {
        itemCount <= 0 -> SpatialXmbNavState(filterFocused = true, itemIndex = 0)
        wasEmpty && nav.filterFocused -> SpatialXmbNavState(filterFocused = false, itemIndex = 0)
        else -> nav.copy(itemIndex = nav.itemIndex.coerceIn(0, itemCount - 1))
    }

internal fun stepSpatialXmbNav(
    state: SpatialXmbNavState,
    direction: Int,
    itemCount: Int,
    columns: Int,
): SpatialXmbNavState {
    val safeCols = columns.coerceAtLeast(1)
    if (itemCount <= 0) return state.copy(filterFocused = true, itemIndex = 0)
    val lastIdx = itemCount - 1
    val clampedItem = state.itemIndex.coerceIn(0, lastIdx)
    if (state.filterFocused) {
        return if (direction == android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
            state.copy(filterFocused = false, itemIndex = clampedItem)
        } else {
            state.copy(itemIndex = clampedItem)
        }
    }
    return when (direction) {
        android.view.KeyEvent.KEYCODE_DPAD_LEFT -> state.copy(itemIndex = (clampedItem - 1).coerceAtLeast(0))
        android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> state.copy(itemIndex = (clampedItem + 1).coerceAtMost(lastIdx))
        android.view.KeyEvent.KEYCODE_DPAD_DOWN -> state.copy(itemIndex = (clampedItem + safeCols).coerceAtMost(lastIdx))
        android.view.KeyEvent.KEYCODE_DPAD_UP ->
            if (clampedItem < safeCols) {
                state.copy(filterFocused = true, itemIndex = clampedItem)
            } else {
                state.copy(itemIndex = (clampedItem - safeCols).coerceAtLeast(0))
            }
        else -> state.copy(itemIndex = clampedItem)
    }
}

fun resolveXmbColumns(
    gridColumns: Int,
    hasAnchor: Boolean = true,
): Int = if (hasAnchor) gridColumns.coerceIn(3, 4) else 5

fun computeCarouselCardPose(
    offset: Int,
    isFocused: Boolean,
): XrCarouselCardPose {
    if (isFocused || offset == 0) {
        return XrCarouselCardPose(1.12f, 0f, 1f, SbsDepthPlane.FOCUSED_GAME)
    }
    val absOffset = abs(offset)
    val rotationY = (offset * -16f).coerceIn(-36f, 36f)
    return if (absOffset == 1) {
        XrCarouselCardPose(0.92f, rotationY, 0.86f, SbsDepthPlane.BACKGROUND_ROWS)
    } else {
        val farAlpha = (0.72f - (absOffset - 2) * 0.14f).coerceAtLeast(0.32f)
        XrCarouselCardPose(0.78f, rotationY, farAlpha, SbsDepthPlane.BACKGROUND_ROWS)
    }
}

fun resolveXmbItemPlane(
    rowIdx: Int,
    focusedRow: Int,
    isFocusedGame: Boolean,
): SbsDepthPlane =
    when {
        isFocusedGame -> SbsDepthPlane.FOCUSED_GAME
        rowIdx == focusedRow -> SbsDepthPlane.FOCUSED_ROW
        else -> SbsDepthPlane.BACKGROUND_ROWS
    }

fun computeXmbRibbonScrollOffsetPx(
    focusedRow: Int,
    rowPitchPx: Float,
    topRestPx: Float,
): Float = topRestPx - focusedRow.coerceAtLeast(0) * rowPitchPx.coerceAtLeast(0f)

fun stepCarouselIndex(
    currentIndex: Int,
    delta: Int,
    itemCount: Int,
): Int = if (itemCount <= 0) 0 else (currentIndex + delta).coerceIn(0, itemCount - 1)

fun stepHomeCategory(
    current: XrHomeCategory,
    delta: Int,
): XrHomeCategory {
    val entries = XrHomeCategory.entries
    return entries[(current.ordinal + delta).coerceIn(0, entries.lastIndex)]
}
