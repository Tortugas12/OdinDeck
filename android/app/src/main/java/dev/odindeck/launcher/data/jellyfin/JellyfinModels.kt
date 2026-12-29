package dev.odindeck.launcher.data.jellyfin

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class JellyfinPublicSystemInfoDto(
    @SerialName("ServerName") val serverName: String = "",
    @SerialName("Version") val version: String = "",
    @SerialName("Id") val id: String = "",
)

@Serializable
data class JellyfinAuthByNameRequest(
    @SerialName("Username") val username: String,
    @SerialName("Pw") val pw: String,
)

@Serializable
data class JellyfinUserDto(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
)

@Serializable
data class JellyfinAuthResponseDto(
    @SerialName("AccessToken") val accessToken: String = "",
    @SerialName("User") val user: JellyfinUserDto? = null,
    @SerialName("ServerId") val serverId: String? = null,
)

@Serializable
data class JellyfinQuickConnectStateDto(
    @SerialName("Secret") val secret: String = "",
    @SerialName("Code") val code: String = "",
    @SerialName("Authenticated") val authenticated: Boolean = false,
)

@Serializable
data class JellyfinQuickConnectAuthRequest(
    @SerialName("Secret") val secret: String,
)

@Serializable
data class JellyfinUserDataDto(
    @SerialName("PlaybackPositionTicks") val playbackPositionTicks: Long = 0L,
    @SerialName("Played") val played: Boolean = false,
    @SerialName("PlayedPercentage") val playedPercentage: Double? = null,
)

@Serializable
data class JellyfinItemDto(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String = "",
    @SerialName("Type") val type: String = "",
    @SerialName("CollectionType") val collectionType: String? = null,
    @SerialName("Overview") val overview: String? = null,
    @SerialName("Genres") val genres: List<String> = emptyList(),
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("ProductionYear") val productionYear: Int? = null,
    @SerialName("CommunityRating") val communityRating: Float? = null,
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("SeasonId") val seasonId: String? = null,
    @SerialName("ParentIndexNumber") val parentIndexNumber: Int? = null,
    @SerialName("IndexNumber") val indexNumber: Int? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String> = emptyMap(),
    @SerialName("BackdropImageTags") val backdropImageTags: List<String> = emptyList(),
    @SerialName("UserData") val userData: JellyfinUserDataDto? = null,
    @SerialName("MediaSources") val mediaSources: List<JellyfinMediaSourceDto> = emptyList(),
    @SerialName("ProviderIds") val providerIds: Map<String, String> = emptyMap(),
)

@Serializable
data class JellyfinItemsResponseDto(
    @SerialName("Items") val items: List<JellyfinItemDto> = emptyList(),
    @SerialName("TotalRecordCount") val totalRecordCount: Int = 0,
)

@Serializable
data class JellyfinDirectPlayProfileDto(
    @SerialName("Container") val container: String = "mp4,mkv,webm,mov,m4v",
    @SerialName("Type") val type: String = "Video",
    @SerialName("VideoCodec") val videoCodec: String = "h264,hevc,vp9,av1",
    @SerialName("AudioCodec") val audioCodec: String = "aac,mp3,opus,flac,vorbis,ac3,eac3",
)

@Serializable
data class JellyfinTranscodingProfileDto(
    @SerialName("Container") val container: String = "ts",
    @SerialName("Type") val type: String = "Video",
    @SerialName("VideoCodec") val videoCodec: String = "h264",
    @SerialName("AudioCodec") val audioCodec: String = "aac",
    @SerialName("Protocol") val protocol: String = "hls",
    @SerialName("Context") val context: String = "Streaming",
)

@Serializable
data class JellyfinDeviceProfileDto(
    @SerialName("Name") val name: String = "OdinDeck Android",
    @SerialName("MaxStreamingBitrate") val maxStreamingBitrate: Long = 120_000_000L,
    @SerialName("DirectPlayProfiles") val directPlayProfiles: List<JellyfinDirectPlayProfileDto> = listOf(JellyfinDirectPlayProfileDto()),
    @SerialName("TranscodingProfiles") val transcodingProfiles: List<JellyfinTranscodingProfileDto> =
        listOf(JellyfinTranscodingProfileDto()),
)

@Serializable
data class JellyfinPlaybackInfoRequestDto(
    @SerialName("UserId") val userId: String? = null,
    @SerialName("EnableDirectPlay") val enableDirectPlay: Boolean = true,
    @SerialName("EnableDirectStream") val enableDirectStream: Boolean = true,
    @SerialName("EnableTranscoding") val enableTranscoding: Boolean = true,
    @SerialName("AutoOpenLiveStream") val autoOpenLiveStream: Boolean = false,
    @SerialName("DeviceProfile") val deviceProfile: JellyfinDeviceProfileDto = JellyfinDeviceProfileDto(),
)

@Serializable
data class JellyfinMediaStreamDto(
    @SerialName("Index") val index: Int = 0,
    @SerialName("Type") val type: String = "",
    @SerialName("Language") val language: String? = null,
    @SerialName("DisplayTitle") val displayTitle: String? = null,
    @SerialName("Codec") val codec: String? = null,
    @SerialName("IsDefault") val isDefault: Boolean = false,
    @SerialName("IsExternal") val isExternal: Boolean = false,
    @SerialName("DeliveryUrl") val deliveryUrl: String? = null,
)

@Serializable
data class JellyfinMediaSourceDto(
    @SerialName("Id") val id: String = "",
    @SerialName("Container") val container: String? = null,
    @SerialName("SupportsDirectPlay") val supportsDirectPlay: Boolean = false,
    @SerialName("SupportsDirectStream") val supportsDirectStream: Boolean = false,
    @SerialName("SupportsTranscoding") val supportsTranscoding: Boolean = false,
    @SerialName("TranscodingUrl") val transcodingUrl: String? = null,
    @SerialName("MediaStreams") val mediaStreams: List<JellyfinMediaStreamDto> = emptyList(),
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("Size") val size: Long? = null,
)

@Serializable
data class JellyfinPlaybackInfoResponseDto(
    @SerialName("MediaSources") val mediaSources: List<JellyfinMediaSourceDto> = emptyList(),
    @SerialName("PlaySessionId") val playSessionId: String? = null,
)

@Serializable
data class JellyfinPlaybackStartDto(
    @SerialName("ItemId") val itemId: String,
    @SerialName("MediaSourceId") val mediaSourceId: String,
    @SerialName("PlaySessionId") val playSessionId: String,
    @SerialName("PositionTicks") val positionTicks: Long = 0L,
    @SerialName("IsPaused") val isPaused: Boolean = false,
    @SerialName("CanSeek") val canSeek: Boolean = true,
    @SerialName("PlayMethod") val playMethod: String = "DirectPlay",
)

@Serializable
data class JellyfinPlaybackProgressDto(
    @SerialName("ItemId") val itemId: String,
    @SerialName("MediaSourceId") val mediaSourceId: String,
    @SerialName("PlaySessionId") val playSessionId: String,
    @SerialName("PositionTicks") val positionTicks: Long,
    @SerialName("IsPaused") val isPaused: Boolean,
    @SerialName("PlayMethod") val playMethod: String = "DirectPlay",
)

@Serializable
data class JellyfinPlaybackStopDto(
    @SerialName("ItemId") val itemId: String,
    @SerialName("MediaSourceId") val mediaSourceId: String,
    @SerialName("PlaySessionId") val playSessionId: String,
    @SerialName("PositionTicks") val positionTicks: Long,
)

@Serializable
data class JellyfinMediaSegmentDto(
    @SerialName("Id") val id: String = "",
    @SerialName("ItemId") val itemId: String = "",
    @SerialName("Type") val type: String = "",
    @SerialName("StartTicks") val startTicks: Long = 0L,
    @SerialName("EndTicks") val endTicks: Long = 0L,
)

@Serializable
data class JellyfinMediaSegmentsResponseDto(
    @SerialName("Items") val items: List<JellyfinMediaSegmentDto> = emptyList(),
)

enum class JellyfinMediaSegmentType(
    val skipButtonLabel: String,
) {
    INTRO("Skip Intro"),
    OUTRO("Skip Credits"),
    RECAP("Skip Recap"),
    PREVIEW("Skip Preview"),
    COMMERCIAL("Skip Ad"),
    UNKNOWN("Skip"),
    ;

    val isSkippable: Boolean
        get() = this == INTRO || this == OUTRO || this == RECAP || this == COMMERCIAL

    companion object {
        fun fromApiType(raw: String): JellyfinMediaSegmentType =
            when (raw.trim().lowercase()) {
                "intro" -> INTRO
                "outro", "credits" -> OUTRO
                "recap" -> RECAP
                "preview" -> PREVIEW
                "commercial" -> COMMERCIAL
                else -> UNKNOWN
            }
    }
}

data class JellyfinMediaSegment(
    val id: String,
    val type: JellyfinMediaSegmentType,
    val startMs: Long,
    val endMs: Long,
)

@Serializable
data class JellyfinExtraConfig(
    val userId: String = "",
    val serverName: String = "",
    val serverId: String = "",
    val serverVersion: String = "",
    val tailscaleUrl: String = "",
    val connectionMode: String = CONNECTION_MODE_AUTO,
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

enum class JellyfinMediaType {
    MOVIE,
    SERIES,
    SEASON,
    EPISODE,
    OTHER,
    ;

    companion object {
        fun fromApiType(raw: String): JellyfinMediaType =
            when (raw.lowercase()) {
                "movie" -> MOVIE
                "series" -> SERIES
                "season" -> SEASON
                "episode" -> EPISODE
                else -> OTHER
            }
    }
}

enum class JellyfinTrackType { AUDIO, SUBTITLE }

data class JellyfinMediaItem(
    val id: String,
    val title: String,
    val type: JellyfinMediaType,
    val overview: String = "",
    val genres: List<String> = emptyList(),
    val year: Int? = null,
    val communityRating: Float? = null,
    val runtimeMs: Long = 0L,
    val resumePositionMs: Long = 0L,
    val isPlayed: Boolean = false,
    val playedPercentage: Float = 0f,
    val seriesId: String? = null,
    val seriesName: String? = null,
    val seasonId: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val primaryImageUrl: String? = null,
    val backdropImageUrl: String? = null,
    val sizeBytes: Long? = null,
    val tmdbId: Int? = null,
)

data class JellyfinTrackOption(
    val index: Int,
    val type: JellyfinTrackType,
    val label: String,
    val language: String? = null,
    val codec: String? = null,
    val isDefault: Boolean = false,
    val isExternal: Boolean = false,
    val deliveryUrl: String? = null,
)

data class JellyfinPlaybackPlan(
    val itemId: String,
    val mediaSourceId: String,
    val playSessionId: String,
    val streamUrl: String,
    val isDirectPlay: Boolean,
    val isHls: Boolean,
    val resumePositionMs: Long = 0L,
    val audioTracks: List<JellyfinTrackOption> = emptyList(),
    val subtitleTracks: List<JellyfinTrackOption> = emptyList(),
    val hlsFallbackUrl: String? = null,
)

data class JellyfinSession(
    val baseUrl: String,
    val userId: String,
    val accessToken: String,
    val deviceId: String,
    val username: String,
    val serverName: String,
    val trustSelfSignedCerts: Boolean,
    val tailscaleUrl: String = "",
    val connectionMode: String = JellyfinExtraConfig.CONNECTION_MODE_AUTO,
)

object JellyfinAuthHeaderBuilder {
    const val TICKS_PER_MS = 10_000L
    const val CLIENT_NAME = "OdinDeck"

    fun build(
        deviceName: String,
        deviceId: String,
        version: String,
        accessToken: String? = null,
        clientName: String = CLIENT_NAME,
    ): String =
        buildString {
            append("MediaBrowser Client=\"").append(sanitize(clientName)).append("\", ")
            append("Device=\"").append(sanitize(deviceName.ifBlank { "Android" })).append("\", ")
            append("DeviceId=\"").append(sanitize(deviceId)).append("\", ")
            append("Version=\"").append(sanitize(version.ifBlank { "1.0.0" })).append("\"")
            if (!accessToken.isNullOrBlank()) {
                append(", Token=\"").append(sanitize(accessToken)).append("\"")
            }
        }

    fun msToTicks(positionMs: Long): Long = positionMs.coerceAtLeast(0L) * TICKS_PER_MS

    fun ticksToMs(ticks: Long?): Long = (ticks ?: 0L).coerceAtLeast(0L) / TICKS_PER_MS

    fun primaryImageUrl(
        baseUrl: String,
        itemId: String,
        fillWidth: Int = 420,
        quality: Int = 90,
    ): String = "${baseUrl.trimEnd('/')}/Items/$itemId/Images/Primary?fillWidth=$fillWidth&quality=$quality"

    fun backdropImageUrl(
        baseUrl: String,
        itemId: String,
        fillWidth: Int = 1280,
        quality: Int = 85,
    ): String = "${baseUrl.trimEnd('/')}/Items/$itemId/Images/Backdrop?fillWidth=$fillWidth&quality=$quality"

    private fun sanitize(value: String): String =
        value
            .replace("\"", "")
            .replace("\r", "")
            .replace("\n", "")
            .trim()
}
