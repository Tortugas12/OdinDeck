package dev.odindeck.launcher.data.romm

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RommUserDto(
    val id: Long,
    val username: String,
    val role: String = "",
)

@Serializable
data class DeviceAuthStartResponse(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_uri") val verificationUri: String,
    @SerialName("verification_uri_complete") val verificationUriComplete: String? = null,
    @SerialName("expires_in") val expiresIn: Int = 600,
    val interval: Int = 5,
)

@Serializable
data class DeviceAuthPollRequest(
    @SerialName("device_code") val deviceCode: String,
)

@Serializable
data class DeviceAuthTokenResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("raw_token") val rawToken: String? = null,
    val token: String? = null,
    val status: String? = null,
) {
    val resolvedToken: String?
        get() = rawToken ?: accessToken ?: token
}

@Serializable
data class TokenExchangeRequest(
    val code: String,
)

@Serializable
data class TokenExchangeResponse(
    @SerialName("raw_token") val rawToken: String? = null,
    val token: String? = null,
) {
    val resolvedToken: String?
        get() = rawToken ?: token
}

@Serializable
data class RommPlatformDto(
    val id: Long,
    val slug: String,
    @SerialName("fs_slug") val fsSlug: String = "",
    val name: String,
    val abbreviation: String? = null,
    @SerialName("rom_count") val romCount: Int = 0,
    @SerialName("fs_size_bytes") val fsSizeBytes: Long = 0L,
    @SerialName("ra_id") val raId: Int? = null,
)

@Serializable
data class RommPageDto(
    val items: List<RommRomDto> = emptyList(),
    val total: Int = 0,
    val limit: Int = 100,
    val offset: Int = 0,
)

@Serializable
data class RommFileDto(
    val id: Long,
    @SerialName("file_name") val fileName: String,
    @SerialName("file_size_bytes") val fileSizeBytes: Long = 0L,
    @SerialName("full_path") val fullPath: String? = null,
)

@Serializable
data class RommRaMetadataDto(
    @SerialName("ra_id") val raId: Int? = null,
    @SerialName("hash_match") val hashMatch: Boolean? = null,
    @SerialName("num_achievements") val numAchievements: Int = 0,
)

@Serializable
data class RommRomDto(
    val id: Long,
    @SerialName("platform_id") val platformId: Long,
    @SerialName("platform_slug") val platformSlug: String = "",
    val name: String,
    @SerialName("fs_name") val fsName: String = "",
    @SerialName("fs_size_bytes") val fsSizeBytes: Long = 0L,
    @SerialName("path_cover_large") val pathCoverLarge: String? = null,
    @SerialName("path_cover_small") val pathCoverSmall: String? = null,
    @SerialName("url_cover") val urlCover: String? = null,
    val summary: String? = null,
    @SerialName("ra_id") val raId: Int? = null,
    @SerialName("ra_hash") val raHash: String? = null,
    @SerialName("ra_metadata") val raMetadata: RommRaMetadataDto? = null,
    val files: List<RommFileDto> = emptyList(),
    @SerialName("updated_at") val updatedAt: String? = null,
)

// Save Sync & Device Sync Protocol DTOs (RomM v5.4)
@Serializable
data class RegisterDeviceRequest(
    val name: String,
    val platform: String = "android",
    @SerialName("sync_mode") val syncMode: String = "api",
    val client: String = "OdinDeck",
)

@Serializable
data class RegisterDeviceResponse(
    val id: String,
    val name: String = "",
)

@Serializable
data class NegotiateSaveItem(
    @SerialName("rom_id") val romId: Long,
    @SerialName("file_name") val fileName: String,
    val slot: String = "autosave",
    val emulator: String,
    @SerialName("content_hash") val contentHash: String,
    @SerialName("updated_at") val updatedAt: String,
    @SerialName("file_size_bytes") val fileSizeBytes: Long,
)

@Serializable
data class NegotiateSyncRequest(
    @SerialName("device_id") val deviceId: String,
    val saves: List<NegotiateSaveItem>,
)

@Serializable
data class NegotiateSaveDecision(
    @SerialName("rom_id") val romId: Long,
    val slot: String = "autosave",
    val action: String, // "upload", "download", "conflict", "noop"
    @SerialName("save_id") val saveId: Long? = null,
    @SerialName("server_hash") val serverHash: String? = null,
    @SerialName("server_updated_at") val serverUpdatedAt: String? = null,
)

@Serializable
data class NegotiateSyncResponse(
    @SerialName("session_id") val sessionId: String,
    val decisions: List<NegotiateSaveDecision> = emptyList(),
)

@Serializable
data class SaveUploadResponse(
    val id: Long,
    @SerialName("rom_id") val romId: Long,
    val slot: String = "autosave",
    @SerialName("file_size_bytes") val fileSizeBytes: Long = 0L,
)

@Serializable
data class PlaySessionReport(
    @SerialName("rom_id") val romId: Long,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String,
    @SerialName("duration_seconds") val durationSeconds: Long,
)

@Serializable
data class CompleteSyncSessionRequest(
    @SerialName("device_id") val deviceId: String,
    @SerialName("play_sessions") val playSessions: List<PlaySessionReport> = emptyList(),
)

@Serializable
data class RommFirmwareDto(
    val id: Long,
    @SerialName("file_name") val fileName: String,
    @SerialName("file_name_no_ext") val fileNameNoExt: String = "",
    @SerialName("file_extension") val fileExtension: String = "",
    @SerialName("file_path") val filePath: String = "",
    @SerialName("file_size_bytes") val fileSizeBytes: Long = 0L,
    @SerialName("full_path") val fullPath: String? = null,
    @SerialName("is_verified") val isVerified: Boolean = false,
    @SerialName("crc_hash") val crcHash: String? = null,
    @SerialName("md5_hash") val md5Hash: String? = null,
    @SerialName("sha1_hash") val sha1Hash: String? = null,
    @SerialName("missing_from_fs") val missingFromFs: Boolean = false,
    @SerialName("platform_id") val platformId: Long? = null,
    @SerialName("platform_slug") val platformSlug: String = "",
)
