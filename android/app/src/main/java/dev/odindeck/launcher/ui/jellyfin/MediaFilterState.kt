package dev.odindeck.launcher.ui.jellyfin

import androidx.compose.runtime.Immutable
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType

enum class MediaWatchFilter(
    val label: String,
) {
    ALL("All"),
    UNWATCHED("Unwatched"),
    IN_PROGRESS("In Progress"),
    WATCHED("Watched"),
}

enum class MediaSortMode(
    val label: String,
) {
    TITLE_ASC("Title A-Z"),
    RECENTLY_ADDED("Recently Added"),
    YEAR_DESC("Year"),
    RATING_DESC("Rating"),
}

enum class MediaTypeFilter(
    val label: String,
) {
    ALL("All"),
    MOVIES("Movies"),
    TV_SHOWS("TV Shows"),
}

enum class MediaSourceFilter(
    val label: String,
) {
    ALL("All"),
    STREAMING("Streaming"),
    LOCAL("Local"),
}

@Immutable
data class MediaFilterState(
    val query: String = "",
    val watchFilter: MediaWatchFilter = MediaWatchFilter.ALL,
    val sortMode: MediaSortMode = MediaSortMode.TITLE_ASC,
    val typeFilter: MediaTypeFilter = MediaTypeFilter.ALL,
    val sourceFilter: MediaSourceFilter = MediaSourceFilter.ALL,
    val selectedGenre: String? = null,
) {
    val isActive: Boolean
        get() =
            query.isNotBlank() ||
                watchFilter != MediaWatchFilter.ALL ||
                sortMode != MediaSortMode.TITLE_ASC ||
                typeFilter != MediaTypeFilter.ALL ||
                sourceFilter != MediaSourceFilter.ALL ||
                selectedGenre != null

    val advancedFilterCount: Int
        get() =
            (if (typeFilter != MediaTypeFilter.ALL) 1 else 0) +
                (if (sourceFilter != MediaSourceFilter.ALL) 1 else 0) +
                (if (selectedGenre != null) 1 else 0)

    fun nextSortMode(): MediaSortMode {
        val entries = MediaSortMode.entries
        return entries[(entries.indexOf(sortMode) + 1) % entries.size]
    }

    fun nextWatchFilter(): MediaWatchFilter {
        val entries = MediaWatchFilter.entries
        return entries[(entries.indexOf(watchFilter) + 1) % entries.size]
    }
}

@Immutable
data class MediaFilterConfig(
    val filterState: MediaFilterState = MediaFilterState(),
    val showFilterBar: Boolean = false,
    val activeEditingFieldKey: String? = null,
    val onToggleFilterBar: () -> Unit = {},
    val onFilterChange: (MediaFilterState) -> Unit = {},
    val onEditingFieldChange: ((String?) -> Unit)? = null,
    val isActiveLayer: Boolean = true,
)

fun extractMediaGenres(items: List<JellyfinMediaItem>): List<String> =
    items
        .asSequence()
        .flatMap { it.genres.asSequence() }
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .sortedBy { it.lowercase() }
        .toList()

fun applyMediaFilters(
    items: List<JellyfinMediaItem>,
    filter: MediaFilterState,
): List<JellyfinMediaItem> {
    val trimmedQuery = filter.query.trim()
    val filtered =
        items.filter { item ->
            matchesQuery(item, trimmedQuery) &&
                matchesWatchFilter(item, filter.watchFilter) &&
                matchesTypeFilter(item, filter.typeFilter) &&
                matchesGenre(item, filter.selectedGenre)
        }
    return when (filter.sortMode) {
        MediaSortMode.TITLE_ASC -> filtered.sortedBy { it.title.lowercase() }
        MediaSortMode.YEAR_DESC ->
            filtered.sortedWith(
                compareByDescending<JellyfinMediaItem> { it.year ?: Int.MIN_VALUE }
                    .thenBy { it.title.lowercase() },
            )
        MediaSortMode.RATING_DESC ->
            filtered.sortedWith(
                compareByDescending<JellyfinMediaItem> { it.communityRating ?: -1f }
                    .thenBy { it.title.lowercase() },
            )
        MediaSortMode.RECENTLY_ADDED -> filtered
    }
}

private fun matchesQuery(
    item: JellyfinMediaItem,
    query: String,
): Boolean {
    if (query.isEmpty()) return true
    return item.title.contains(query, ignoreCase = true) ||
        item.seriesName?.contains(query, ignoreCase = true) == true ||
        item.overview.contains(query, ignoreCase = true) ||
        item.genres.any { it.contains(query, ignoreCase = true) }
}

private fun matchesWatchFilter(
    item: JellyfinMediaItem,
    watchFilter: MediaWatchFilter,
): Boolean =
    when (watchFilter) {
        MediaWatchFilter.ALL -> true
        MediaWatchFilter.UNWATCHED -> !item.isPlayed && item.resumePositionMs <= 0L
        MediaWatchFilter.IN_PROGRESS -> !item.isPlayed && item.resumePositionMs > 0L
        MediaWatchFilter.WATCHED -> item.isPlayed
    }

private fun matchesTypeFilter(
    item: JellyfinMediaItem,
    typeFilter: MediaTypeFilter,
): Boolean =
    when (typeFilter) {
        MediaTypeFilter.ALL -> true
        MediaTypeFilter.MOVIES -> item.type == JellyfinMediaType.MOVIE
        MediaTypeFilter.TV_SHOWS -> item.type == JellyfinMediaType.SERIES
    }

private fun matchesGenre(
    item: JellyfinMediaItem,
    selectedGenre: String?,
): Boolean {
    if (selectedGenre.isNullOrBlank()) return true
    return item.genres.any { it.trim().equals(selectedGenre.trim(), ignoreCase = true) }
}

fun buildActiveMediaFilterSummary(filter: MediaFilterState): List<String> =
    buildList {
        if (filter.query.isNotBlank()) add("\"${filter.query.trim()}\"")
        if (filter.watchFilter != MediaWatchFilter.ALL) add(filter.watchFilter.label)
        if (filter.sortMode != MediaSortMode.TITLE_ASC) add("Sort: ${filter.sortMode.label}")
        if (filter.typeFilter != MediaTypeFilter.ALL) add(filter.typeFilter.label)
        if (filter.sourceFilter != MediaSourceFilter.ALL) add(filter.sourceFilter.label)
        filter.selectedGenre?.let { add(it) }
    }

fun matchesSourceFilter(
    isStreaming: Boolean,
    isLocal: Boolean,
    sourceFilter: MediaSourceFilter,
): Boolean =
    when (sourceFilter) {
        MediaSourceFilter.ALL -> true
        MediaSourceFilter.STREAMING -> isStreaming
        MediaSourceFilter.LOCAL -> isLocal
    }

fun applyUnifiedMediaFilters(
    items: List<UnifiedMediaItem>,
    filter: MediaFilterState,
): List<UnifiedMediaItem> {
    val sourceMatched = items.filter { matchesSourceFilter(it.isStreaming, it.isLocal, filter.sourceFilter) }
    val byId = sourceMatched.associateBy { it.item.id }
    return applyMediaFilters(sourceMatched.map { it.item }, filter).mapNotNull { byId[it.id] }
}
