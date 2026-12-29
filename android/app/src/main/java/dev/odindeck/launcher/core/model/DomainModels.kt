package dev.odindeck.launcher.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class SourceType {
    ROMM,
    LOCAL,
    PLAYNITE_PC,
    ANDROID_APP,
    LOCAL_ROM,
}

@Serializable
enum class ControllerSupport {
    FULL,
    PARTIAL,
    UNKNOWN,
}

@Serializable
enum class InstallFilter {
    ALL,
    INSTALLED,
    NOT_INSTALLED,
}

@Serializable
enum class SortMode {
    RECENT,
    NAME_ASC,
    NAME_DESC,
    RECENTLY_ADDED,
    MOST_PLAYED,
}

@Serializable
enum class ControllerFilter {
    ANY,
    FULL_ONLY,
    PARTIAL_OR_FULL,
}

@Immutable
data class FilterState(
    val query: String = "",
    val installFilter: InstallFilter = InstallFilter.ALL,
    val sortMode: SortMode = SortMode.RECENT,
    val controllerFilter: ControllerFilter = ControllerFilter.ANY,
    val showHidden: Boolean = false,
    val favoritesOnly: Boolean = false,
    val completionFilter: CompletionStatus? = null,
    val collectionId: String? = null,
) {
    val advancedFilterCount: Int
        get() =
            (if (controllerFilter != ControllerFilter.ANY) 1 else 0) +
                (if (completionFilter != null) 1 else 0) +
                (if (collectionId != null) 1 else 0)

    val hasActiveFilters: Boolean
        get() =
            query.isNotBlank() ||
                installFilter != InstallFilter.ALL ||
                sortMode != SortMode.RECENT ||
                favoritesOnly ||
                showHidden ||
                advancedFilterCount > 0

    fun nextInstallFilter(): InstallFilter {
        val entries = InstallFilter.entries
        return entries[(entries.indexOf(installFilter) + 1) % entries.size]
    }

    fun nextSortMode(): SortMode {
        val entries = SortMode.entries
        return entries[(entries.indexOf(sortMode) + 1) % entries.size]
    }
}

@Immutable
data class PlatformItem(
    val id: String,
    val slug: String,
    val fsSlug: String,
    val name: String,
    val abbreviation: String,
    val sourceType: SourceType,
    val romCount: Int,
    val installedCount: Int,
    val totalSizeBytes: Long,
    val raPlatformId: Int? = null,
    val customIconPath: String? = null,
    val isPcHostOnline: Boolean = false,
    val isFavorite: Boolean = false,
)

@Immutable
data class GameItem(
    val id: String,
    val remoteId: String,
    val platformId: String,
    val platformSlug: String,
    val sourceType: SourceType,
    val title: String,
    val sortTitle: String,
    val isInstalled: Boolean,
    val isInstalling: Boolean = false,
    val localPath: String? = null,
    val coverUrl: String? = null,
    val heroUrl: String? = null,
    val customCoverPath: String? = null,
    val customHeroPath: String? = null,
    val fileSizeBytes: Long = 0L,
    val lastPlayedAt: Long? = null,
    val addedAt: Long = 0L,
    val playCount: Int = 0,
    val playtimeSeconds: Long = 0L,
    val controllerSupport: ControllerSupport = ControllerSupport.UNKNOWN,
    val raGameId: Int? = null,
    val raHash: String? = null,
    val raHashMatched: Boolean = false,
    val raEarnedCount: Int = 0,
    val raTotalCount: Int = 0,
    val steamAppId: String? = null,
    val apolloAppUuid: String? = null,
    val apolloAppId: String? = null,
    val pcSourceStore: String? = null,
    val summary: String? = null,
    val isFavorite: Boolean = false,
    val isHidden: Boolean = false,
    val completionStatus: CompletionStatus = CompletionStatus.NONE,
    val discGroupKey: String? = null,
    val discCount: Int = 1,
    val developer: String? = null,
    val publisher: String? = null,
    val releaseYear: Int? = null,
    val genres: String? = null,
    val rating: Float? = null,
    val clearLogoUrl: String? = null,
    val screenshotUrls: List<String> = emptyList(),
    val videoPreviewUrl: String? = null,
) {
    val effectiveCover: String?
        get() = customCoverPath?.takeIf { it.isNotBlank() } ?: coverUrl

    val effectiveHero: String?
        get() = customHeroPath?.takeIf { it.isNotBlank() } ?: heroUrl
}
