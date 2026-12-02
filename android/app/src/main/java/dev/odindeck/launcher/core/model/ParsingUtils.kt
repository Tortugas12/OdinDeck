package dev.odindeck.launcher.core.model

/**
 * Pure Kotlin parsing and normalization utilities for messy real-world ROM filenames,
 * Playnite features, and Libretro thumbnail paths.
 */
object ParsingUtils {
    private val DISC_REGEX =
        Regex(
            pattern = """(?i)[\s._-]*[\(\[]?(?:disc|disk|cd|side)\s*(\d+)[\)\]]?""",
        )
    private val LIBRETRO_INVALID_CHARS = Regex("""[&*/:`<>?\\|"]""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    data class MultiDiscInfo(
        val baseTitle: String,
        val discNumber: Int?,
        val isMultiDisc: Boolean,
    )

    fun parseMultiDiscName(fileName: String): MultiDiscInfo {
        val withoutExt = fileName.substringBeforeLast('.')
        val match = DISC_REGEX.find(withoutExt)
        if (match == null) {
            return MultiDiscInfo(
                baseTitle = withoutExt.trim(),
                discNumber = null,
                isMultiDisc = false,
            )
        }
        val discNum = match.groupValues.getOrNull(1)?.toIntOrNull()
        val stripped =
            withoutExt
                .replace(DISC_REGEX, " ")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
        return MultiDiscInfo(
            baseTitle = stripped,
            discNumber = discNum,
            isMultiDisc = true,
        )
    }

    fun normalizeControllerSupport(rawFeatures: Collection<String>): ControllerSupport {
        var foundPartial = false
        for (raw in rawFeatures) {
            val normalized = raw.trim().lowercase()
            if (normalized.isEmpty()) continue
            when {
                normalized.contains("full controller") ||
                    normalized == "controller support" ||
                    normalized == "gamepad" -> return ControllerSupport.FULL

                normalized.contains("partial controller") ||
                    normalized.contains("partial gamepad") -> foundPartial = true
            }
        }
        return if (foundPartial) ControllerSupport.PARTIAL else ControllerSupport.UNKNOWN
    }

    fun sanitizeLibretroTitle(title: String): String = LIBRETRO_INVALID_CHARS.replace(title.trim(), "_")

    fun normalizeMatchKey(title: String): String = title.lowercase().replace(Regex("""[^a-z0-9]"""), "")

    fun applyFilterAndSort(
        games: List<GameItem>,
        filter: FilterState,
    ): List<GameItem> {
        val query = filter.query.trim().lowercase()
        val filtered = games.filter { matchesFilter(it, filter, query) }
        return sortGames(filtered, filter.sortMode)
    }

    private fun matchesFilter(
        game: GameItem,
        filter: FilterState,
        query: String,
    ): Boolean {
        val visibleMatch = filter.showHidden || !game.isHidden
        val queryMatch =
            query.isEmpty() ||
                game.title.lowercase().contains(query) ||
                game.platformSlug.lowercase().contains(query)
        val installMatch =
            when (filter.installFilter) {
                InstallFilter.ALL -> true
                InstallFilter.INSTALLED -> game.isInstalled
                InstallFilter.NOT_INSTALLED -> !game.isInstalled
            }
        val controllerMatch = matchesControllerFilter(game.controllerSupport, filter.controllerFilter)
        val completionMatch = filter.completionFilter == null || game.completionStatus == filter.completionFilter
        val favoriteMatch = !filter.favoritesOnly || game.isFavorite
        return visibleMatch && queryMatch && installMatch && controllerMatch && completionMatch && favoriteMatch
    }

    private fun matchesControllerFilter(
        support: ControllerSupport,
        filter: ControllerFilter,
    ): Boolean =
        when (filter) {
            ControllerFilter.ANY -> true
            ControllerFilter.FULL_ONLY -> support == ControllerSupport.FULL
            ControllerFilter.PARTIAL_OR_FULL ->
                support == ControllerSupport.FULL || support == ControllerSupport.PARTIAL
        }

    private fun sortGames(
        games: List<GameItem>,
        sortMode: SortMode,
    ): List<GameItem> =
        when (sortMode) {
            SortMode.RECENT ->
                games.sortedWith(
                    compareByDescending<GameItem> { it.lastPlayedAt ?: 0L }
                        .thenBy { it.sortTitle.lowercase() },
                )
            SortMode.NAME_ASC -> games.sortedBy { it.sortTitle.lowercase() }
            SortMode.NAME_DESC -> games.sortedByDescending { it.sortTitle.lowercase() }
            SortMode.RECENTLY_ADDED ->
                games.sortedWith(
                    compareByDescending<GameItem> { it.addedAt }
                        .thenBy { it.sortTitle.lowercase() },
                )
            SortMode.MOST_PLAYED ->
                games.sortedWith(
                    compareByDescending<GameItem> { it.playtimeSeconds }
                        .thenByDescending { it.playCount }
                        .thenBy { it.sortTitle.lowercase() },
                )
        }

    fun formatPlaytime(seconds: Long): String =
        when {
            seconds <= 0L -> "Unplayed"
            seconds < 60L -> "< 1m"
            seconds < 3600L -> "${seconds / 60L}m"
            else -> {
                val hours = seconds / 3600L
                val mins = (seconds % 3600L) / 60L
                if (mins == 0L) "${hours}h" else "${hours}h ${mins}m"
            }
        }

    fun formatRelativeTime(
        epochMs: Long?,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        if (epochMs == null || epochMs <= 0L) return "Never"
        val diffSec = ((nowMs - epochMs) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 60L -> "Just now"
            diffSec < 3600L -> "${diffSec / 60L}m ago"
            diffSec < 86_400L -> "${diffSec / 3600L}h ago"
            diffSec < 2_592_000L -> "${diffSec / 86_400L}d ago"
            else -> "${diffSec / 2_592_000L}mo ago"
        }
    }

    fun formatByteSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        val kb = 1_024L
        val mb = kb * 1_024L
        val gb = mb * 1_024L
        return when {
            safe >= gb -> String.format(java.util.Locale.US, "%.1f GB", safe.toDouble() / gb)
            safe >= mb -> "${safe / mb} MB"
            safe >= kb -> "${safe / kb} KB"
            else -> "$safe B"
        }
    }
}
