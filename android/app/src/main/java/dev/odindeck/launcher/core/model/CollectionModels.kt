package dev.odindeck.launcher.core.model

import androidx.compose.runtime.Immutable

enum class CompletionStatus(
    val label: String,
) {
    NONE("None"),
    PLAYING("Playing"),
    BACKLOG("Backlog"),
    BEATEN("Beaten"),
    COMPLETED_100("100%"),
    DROPPED("Dropped"),
    ;

    fun next(): CompletionStatus {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromName(raw: String?): CompletionStatus = entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NONE
    }
}

enum class SmartCollectionType(
    val id: String,
    val label: String,
) {
    UNPLAYED("smart:unplayed", "Unplayed"),
    PLAYING("smart:playing", "Playing"),
    BACKLOG("smart:backlog", "Backlog"),
    RA_ACTIVE("smart:ra_active", "RA Active"),
    RECENTLY_ADDED("smart:recent_added", "Recently Added"),
    ;

    companion object {
        fun fromId(raw: String?): SmartCollectionType? = entries.firstOrNull { it.id == raw }
    }
}

@Immutable
data class GameCollection(
    val id: String,
    val name: String,
    val gameIds: Set<String> = emptySet(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Immutable
data class StorageSystemBreakdown(
    val canonicalSlug: String,
    val platformName: String,
    val installedCount: Int,
    val totalBytes: Long,
)

@Immutable
data class NextAchievementTarget(
    val game: GameItem,
    val remaining: Int,
    val completionPercent: Int,
)

@Immutable
data class SystemPlaytimeEntry(
    val canonicalSlug: String,
    val platformName: String,
    val playtimeSeconds: Long,
    val gameCount: Int,
)

@Immutable
data class StatsDashboardSnapshot(
    val totalGames: Int = 0,
    val installedGames: Int = 0,
    val totalPlaytimeSeconds: Long = 0L,
    val completedGames: Int = 0,
    val backlogCount: Int = 0,
    val playingCount: Int = 0,
    val totalRaEarned: Int = 0,
    val totalRaPossible: Int = 0,
    val systemPlaytime: List<SystemPlaytimeEntry> = emptyList(),
    val nextAchievementTarget: NextAchievementTarget? = null,
)

object SmartCollectionEvaluator {
    fun filterGames(
        type: SmartCollectionType,
        games: List<GameItem>,
    ): List<GameItem> =
        when (type) {
            SmartCollectionType.UNPLAYED ->
                games.filter { !it.isHidden && it.playtimeSeconds <= 0L && it.playCount == 0 }
            SmartCollectionType.PLAYING ->
                games.filter { !it.isHidden && it.completionStatus == CompletionStatus.PLAYING }
            SmartCollectionType.BACKLOG ->
                games.filter { !it.isHidden && it.completionStatus == CompletionStatus.BACKLOG }
            SmartCollectionType.RA_ACTIVE ->
                games.filter { !it.isHidden && it.raTotalCount > 0 && it.raEarnedCount < it.raTotalCount }
            SmartCollectionType.RECENTLY_ADDED ->
                games
                    .filter { !it.isHidden && it.addedAt > 0L }
                    .sortedByDescending { it.addedAt }
        }

    fun resolveCollectionGames(
        collectionId: String?,
        games: List<GameItem>,
        customCollections: List<GameCollection>,
    ): List<GameItem> {
        if (collectionId.isNullOrBlank()) return games
        val smart = SmartCollectionType.fromId(collectionId)
        if (smart != null) return filterGames(smart, games)
        val custom = customCollections.firstOrNull { it.id == collectionId } ?: return emptyList()
        return games.filter { it.id in custom.gameIds }
    }

    fun buildStorageBreakdown(
        games: List<GameItem>,
        platforms: List<PlatformItem>,
    ): List<StorageSystemBreakdown> {
        val platformNames =
            platforms.associate { p ->
                PlatformCanonicalizer.canonicalSlug(p.fsSlug.ifBlank { p.slug }) to p.name
            }
        return games
            .filter { it.isInstalled && !it.isHidden && it.sourceType != SourceType.ANDROID_APP }
            .groupBy { PlatformCanonicalizer.canonicalSlug(it.platformSlug) }
            .map { (slug, group) ->
                val name = platformNames[slug] ?: PlatformCanonicalizer.displayNameAndAbbreviation(slug).first
                StorageSystemBreakdown(
                    canonicalSlug = slug,
                    platformName = name,
                    installedCount = group.size,
                    totalBytes = group.sumOf { it.fileSizeBytes.coerceAtLeast(0L) },
                )
            }.sortedWith(
                compareByDescending<StorageSystemBreakdown> { it.totalBytes }
                    .thenByDescending { it.installedCount },
            )
    }

    fun buildStatsSnapshot(
        games: List<GameItem>,
        platforms: List<PlatformItem>,
    ): StatsDashboardSnapshot {
        val visible = games.filter { !it.isHidden }
        val platformNames =
            platforms.associate { p ->
                PlatformCanonicalizer.canonicalSlug(p.fsSlug.ifBlank { p.slug }) to p.name
            }
        val systemPlaytime =
            visible
                .filter { it.playtimeSeconds > 0L }
                .groupBy { PlatformCanonicalizer.canonicalSlug(it.platformSlug) }
                .map { (slug, group) ->
                    val name = platformNames[slug] ?: PlatformCanonicalizer.displayNameAndAbbreviation(slug).first
                    SystemPlaytimeEntry(
                        canonicalSlug = slug,
                        platformName = name,
                        playtimeSeconds = group.sumOf { it.playtimeSeconds },
                        gameCount = group.size,
                    )
                }.sortedByDescending { it.playtimeSeconds }

        val raCandidates = visible.filter { it.raTotalCount > 0 && it.raEarnedCount < it.raTotalCount }
        val bestRa =
            raCandidates
                .maxByOrNull { (it.raEarnedCount * 1000) / it.raTotalCount.coerceAtLeast(1) }
                ?.let { g ->
                    val pct = ((g.raEarnedCount * 100f) / g.raTotalCount.coerceAtLeast(1)).toInt().coerceIn(0, 99)
                    NextAchievementTarget(game = g, remaining = g.raTotalCount - g.raEarnedCount, completionPercent = pct)
                }

        return StatsDashboardSnapshot(
            totalGames = visible.size,
            installedGames = visible.count { it.isInstalled },
            totalPlaytimeSeconds = visible.sumOf { it.playtimeSeconds },
            completedGames =
                visible.count {
                    it.completionStatus == CompletionStatus.BEATEN ||
                        it.completionStatus == CompletionStatus.COMPLETED_100
                },
            backlogCount = visible.count { it.completionStatus == CompletionStatus.BACKLOG },
            playingCount = visible.count { it.completionStatus == CompletionStatus.PLAYING },
            totalRaEarned = visible.sumOf { it.raEarnedCount },
            totalRaPossible = visible.sumOf { it.raTotalCount },
            systemPlaytime = systemPlaytime,
            nextAchievementTarget = bestRa,
        )
    }
}
