package dev.odindeck.launcher.data.seerr

import kotlinx.serialization.Serializable

@Serializable
data class SeerrExtraConfig(
    val tailscaleUrl: String = "",
    val connectionMode: String = CONNECTION_MODE_AUTO,
    val serverVersion: String = "",
) {
    companion object {
        const val CONNECTION_MODE_AUTO = "AUTO"
        const val CONNECTION_MODE_LAN = "LAN"
        const val CONNECTION_MODE_TAILSCALE = "TAILSCALE"

        fun normalizeConnectionMode(raw: String?): String =
            when (raw?.trim()?.uppercase()) {
                CONNECTION_MODE_LAN, "PREFER_LAN" -> CONNECTION_MODE_LAN
                CONNECTION_MODE_TAILSCALE, "FORCE_TAILSCALE" -> CONNECTION_MODE_TAILSCALE
                else -> CONNECTION_MODE_AUTO
            }
    }
}

@Serializable
data class SeerrStatusDto(
    val version: String = "",
    val commitTag: String = "",
    val updateAvailable: Boolean = false,
)

@Serializable
data class SeerrUserDto(
    val id: Int = 0,
    val email: String = "",
    val username: String = "",
    val displayName: String = "",
    val plexUsername: String = "",
    val jellyfinUsername: String = "",
    val permissions: Long = 0L,
    val avatar: String = "",
) {
    val resolvedName: String
        get() =
            displayName
                .ifBlank { username }
                .ifBlank { jellyfinUsername }
                .ifBlank { plexUsername }
                .ifBlank { email }
}

@Serializable
data class SeerrGenreDto(
    val id: Int = 0,
    val name: String = "",
)

@Serializable
data class SeerrSeasonDto(
    val id: Int = 0,
    val seasonNumber: Int = 0,
    val name: String = "",
    val episodeCount: Int = 0,
    val airDate: String? = null,
    val posterPath: String? = null,
    val overview: String? = null,
)

@Serializable
data class SeerrSeasonStatusDto(
    val id: Int = 0,
    val seasonNumber: Int = 0,
    val status: Int = 1,
    val status4k: Int = 1,
)

@Serializable
data class SeerrDownloadStatusDto(
    val title: String = "",
    val size: Long = 0L,
    val sizeLeft: Long = 0L,
    val status: String = "",
    val timeLeft: String? = null,
    val estimatedCompletionTime: String? = null,
    val externalId: Int? = null,
    val mediaType: String? = null,
)

@Serializable
data class SeerrRequestSeasonDto(
    val id: Int = 0,
    val seasonNumber: Int = 0,
    val status: Int = 1,
)

@Serializable
data class SeerrMediaInfoDto(
    val id: Int = 0,
    val tmdbId: Int = 0,
    val tvdbId: Int? = null,
    val imdbId: String? = null,
    val mediaType: String = "",
    val status: Int = 1,
    val status4k: Int = 1,
    val seasons: List<SeerrSeasonStatusDto> = emptyList(),
    val requests: List<SeerrRequestDto> = emptyList(),
    val downloadStatus: List<SeerrDownloadStatusDto> = emptyList(),
    val downloadStatus4k: List<SeerrDownloadStatusDto> = emptyList(),
)

@Serializable
data class SeerrRequestDto(
    val id: Int = 0,
    val status: Int = 1,
    val type: String = "",
    val is4k: Boolean = false,
    val createdAt: String = "",
    val updatedAt: String = "",
    val requestedBy: SeerrUserDto? = null,
    val media: SeerrMediaInfoDto? = null,
    val seasons: List<SeerrRequestSeasonDto> = emptyList(),
)

@Serializable
data class SeerrMediaResultDto(
    val id: Int = 0,
    val mediaType: String = "",
    val title: String? = null,
    val name: String? = null,
    val originalTitle: String? = null,
    val originalName: String? = null,
    val overview: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val releaseDate: String? = null,
    val firstAirDate: String? = null,
    val voteAverage: Double? = null,
    val genreIds: List<Int> = emptyList(),
    val mediaInfo: SeerrMediaInfoDto? = null,
) {
    val resolvedTitle: String
        get() =
            title
                ?.takeIf { it.isNotBlank() }
                ?: name?.takeIf { it.isNotBlank() }
                ?: originalTitle?.takeIf { it.isNotBlank() }
                ?: originalName.orEmpty()

    val resolvedDate: String
        get() = releaseDate?.takeIf { it.isNotBlank() } ?: firstAirDate.orEmpty()

    val resolvedYear: Int?
        get() = resolvedDate.take(4).toIntOrNull()
}

@Serializable
data class SeerrMovieDetailDto(
    val id: Int = 0,
    val imdbId: String? = null,
    val title: String = "",
    val originalTitle: String = "",
    val overview: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val releaseDate: String? = null,
    val runtime: Int? = null,
    val voteAverage: Double? = null,
    val tagline: String? = null,
    val genres: List<SeerrGenreDto> = emptyList(),
    val mediaInfo: SeerrMediaInfoDto? = null,
) {
    val resolvedYear: Int? get() = releaseDate?.take(4)?.toIntOrNull()
}

@Serializable
data class SeerrTvDetailDto(
    val id: Int = 0,
    val name: String = "",
    val originalName: String = "",
    val overview: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val firstAirDate: String? = null,
    val numberOfSeasons: Int = 0,
    val numberOfEpisodes: Int = 0,
    val voteAverage: Double? = null,
    val tagline: String? = null,
    val genres: List<SeerrGenreDto> = emptyList(),
    val seasons: List<SeerrSeasonDto> = emptyList(),
    val mediaInfo: SeerrMediaInfoDto? = null,
) {
    val resolvedYear: Int? get() = firstAirDate?.take(4)?.toIntOrNull()
}

@Serializable
data class SeerrPagedResponseDto<T>(
    val page: Int = 1,
    val totalPages: Int = 1,
    val totalResults: Int = 0,
    val results: List<T> = emptyList(),
)

@Serializable
data class SeerrPageInfoDto(
    val pages: Int = 1,
    val pageSize: Int = 20,
    val results: Int = 0,
    val page: Int = 1,
)

@Serializable
data class SeerrRequestsPageDto(
    val pageInfo: SeerrPageInfoDto = SeerrPageInfoDto(),
    val results: List<SeerrRequestDto> = emptyList(),
)

@Serializable
data class SeerrCreateRequestBody(
    val mediaType: String,
    val mediaId: Int,
    val seasons: List<Int>? = null,
    val is4k: Boolean = false,
)

enum class SeerrMediaType(
    val apiValue: String,
    val label: String,
) {
    MOVIE("movie", "Movie"),
    TV("tv", "TV Show"),
    ;

    companion object {
        fun fromApi(raw: String?): SeerrMediaType? =
            when (raw?.trim()?.lowercase()) {
                "movie" -> MOVIE
                "tv" -> TV
                else -> null
            }
    }
}

enum class SeerrMediaStatus(
    val code: Int,
    val label: String,
) {
    UNKNOWN(1, "Not Requested"),
    PENDING(2, "Pending"),
    PROCESSING(3, "Processing"),
    PARTIALLY_AVAILABLE(4, "Partially Available"),
    AVAILABLE(5, "Available"),
    ;

    val isAvailableOrPartial: Boolean
        get() = this == AVAILABLE || this == PARTIALLY_AVAILABLE

    companion object {
        fun fromCode(code: Int?): SeerrMediaStatus = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

enum class SeerrRequestStatus(
    val code: Int,
    val label: String,
) {
    PENDING_APPROVAL(1, "Pending"),
    APPROVED(2, "Approved"),
    DECLINED(3, "Declined"),
    FAILED(4, "Failed"),
    COMPLETED(5, "Completed"),
    ;

    companion object {
        fun fromCode(code: Int?): SeerrRequestStatus = entries.firstOrNull { it.code == code } ?: PENDING_APPROVAL
    }
}

object SeerrPermission {
    const val ADMIN = 2L
    const val MANAGE_REQUESTS = 4L
    const val REQUEST = 32L
    const val REQUEST_4K = 1_024L
    const val REQUEST_4K_MOVIE = 2_048L
    const val REQUEST_4K_TV = 4_096L
    const val REQUEST_MOVIE = 262_144L
    const val REQUEST_TV = 524_288L

    fun has(
        mask: Long,
        flag: Long,
    ): Boolean = (mask and ADMIN) != 0L || (mask and flag) != 0L

    fun canManageRequests(mask: Long): Boolean = has(mask, MANAGE_REQUESTS)

    fun canRequestMovie(mask: Long): Boolean = has(mask, REQUEST) || has(mask, REQUEST_MOVIE)

    fun canRequestTv(mask: Long): Boolean = has(mask, REQUEST) || has(mask, REQUEST_TV)

    fun canRequest4kMovie(mask: Long): Boolean = has(mask, REQUEST_4K) || has(mask, REQUEST_4K_MOVIE)

    fun canRequest4kTv(mask: Long): Boolean = has(mask, REQUEST_4K) || has(mask, REQUEST_4K_TV)
}

object SeerrImageUrls {
    private const val TMDB_POSTER_BASE = "https://image.tmdb.org/t/p/w500"
    private const val TMDB_BACKDROP_BASE = "https://image.tmdb.org/t/p/w1280"

    fun poster(path: String?): String? = buildUrl(TMDB_POSTER_BASE, path)

    fun backdrop(path: String?): String? = buildUrl(TMDB_BACKDROP_BASE, path)

    private fun buildUrl(
        base: String,
        path: String?,
    ): String? {
        val clean = path?.trim()?.takeIf { it.isNotBlank() } ?: return null
        if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            return clean
        }
        return if (clean.startsWith("/")) "$base$clean" else "$base/$clean"
    }
}
