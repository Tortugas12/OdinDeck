package dev.odindeck.launcher.data.redump

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RedumpHealthDto(
    val status: String = "",
    val version: String = "",
)

@Serializable
data class RedumpUserDto(
    val id: Int = 0,
    val username: String = "",
    val role: String = "viewer",
    val permissions: Map<String, Boolean> = emptyMap(),
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("auth_type") val authType: String = "token",
)

@Serializable
data class RedumpCatalogDto(
    val id: Int = 0,
    @SerialName("info_hash") val infoHash: String = "",
    val name: String = "",
    @SerialName("system_slug") val systemSlug: String = "",
    @SerialName("total_files") val totalFiles: Int = 0,
    @SerialName("total_size") val totalSize: Long = 0L,
)

@Serializable
data class RedumpCatalogDiscDto(
    @SerialName("file_index") val fileIndex: Int = 0,
    val filename: String = "",
    @SerialName("clean_title") val cleanTitle: String = "",
    @SerialName("disc_number") val discNumber: Int? = null,
    val region: String = "",
    @SerialName("size_bytes") val sizeBytes: Long = 0L,
    val status: String = "available",
)

@Serializable
data class RedumpCatalogGameDto(
    @SerialName("catalog_id") val catalogId: Int = 0,
    @SerialName("catalog_name") val catalogName: String = "",
    @SerialName("info_hash") val infoHash: String = "",
    @SerialName("system_slug") val systemSlug: String = "",
    @SerialName("game_group") val gameGroup: String = "",
    val region: String = "",
    @SerialName("disc_count") val discCount: Int = 1,
    @SerialName("total_size") val totalSize: Long = 0L,
    val status: String = "available",
    @SerialName("in_library") val inLibrary: Boolean = false,
    @SerialName("file_indices") val fileIndices: List<Int> = emptyList(),
    val discs: List<RedumpCatalogDiscDto> = emptyList(),
)

@Serializable
data class RedumpCatalogSearchResponseDto(
    val items: List<RedumpCatalogGameDto> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    @SerialName("page_size") val pageSize: Int = 50,
    @SerialName("total_pages") val totalPages: Int = 1,
    @SerialName("available_regions") val availableRegions: List<String> = emptyList(),
    val sort: String = "name_asc",
)

@Serializable
data class RedumpLiveTorrentDto(
    val name: String = "",
    @SerialName("progress_pct") val progressPct: Double = 0.0,
    @SerialName("download_speed") val downloadSpeed: Long = 0L,
    @SerialName("upload_speed") val uploadSpeed: Long = 0L,
    val peers: Int = 0,
    val seeds: Int = 0,
    @SerialName("eta_seconds") val etaSeconds: Int = 0,
    val state: String = "",
    val ratio: Double = 0.0,
    @SerialName("seeding_time") val seedingTime: Long = 0L,
    @SerialName("seeding_time_seconds") val seedingTimeSeconds: Long = 0L,
) {
    val resolvedSeedingTimeSeconds: Long get() = maxOf(seedingTime, seedingTimeSeconds)
}

@Serializable
data class RedumpLiveStatusResponseDto(
    val torrents: Map<String, RedumpLiveTorrentDto> = emptyMap(),
)

@Serializable
data class RedumpCatalogDownloadRequest(
    @SerialName("catalog_id") val catalogId: Int,
    @SerialName("file_indices") val fileIndices: List<Int>,
)

@Serializable
data class RedumpCatalogCancelRequest(
    @SerialName("catalog_id") val catalogId: Int,
    @SerialName("file_indices") val fileIndices: List<Int>,
)

@Serializable
data class RedumpStopTorrentRequest(
    @SerialName("info_hash") val infoHash: String,
)

@Serializable
data class RedumpActionResponseDto(
    val stopped: Boolean = false,
    val cancelled: Boolean = false,
    val deleted: Int = 0,
    @SerialName("romm_scan_status") val rommScanStatus: String = "",
)

@Serializable
data class RedumpTrashItemDto(
    val id: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("system_slug") val systemSlug: String = "",
    @SerialName("original_rel_path") val originalRelPath: String = "",
    @SerialName("size_bytes") val sizeBytes: Long = 0L,
    @SerialName("deleted_by_username") val deletedByUsername: String? = null,
    @SerialName("deleted_at") val deletedAt: String = "",
    @SerialName("expires_at") val expiresAt: String = "",
    @SerialName("time_remaining") val timeRemaining: String = "",
    @SerialName("can_restore") val canRestore: Boolean = false,
)
