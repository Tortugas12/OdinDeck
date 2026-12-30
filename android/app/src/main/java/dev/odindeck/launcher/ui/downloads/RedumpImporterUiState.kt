package dev.odindeck.launcher.ui.downloads

import androidx.compose.runtime.Immutable
import dev.odindeck.launcher.data.redump.RedumpCatalogDto
import dev.odindeck.launcher.data.redump.RedumpCatalogGameDto
import dev.odindeck.launcher.data.redump.RedumpLiveTorrentDto
import dev.odindeck.launcher.data.redump.RedumpRepository
import dev.odindeck.launcher.data.redump.RedumpTrashItemDto
import dev.odindeck.launcher.data.redump.RedumpUserDto

@Immutable
data class RedumpPermissionsUi(
    val isAdmin: Boolean = false,
    val canDownload: Boolean = false,
    val canViewTrash: Boolean = false,
    val canEmptyTrash: Boolean = false,
)

enum class RedumpLiveItemKind {
    ACTIVE_DOWNLOAD,
    IMPORTING,
    SEEDING,
}

@Immutable
data class RedumpLiveQueueItemUi(
    val infoHash: String,
    val title: String,
    val systemSlug: String,
    val catalogId: Int?,
    val fileIndices: List<Int>,
    val kind: RedumpLiveItemKind,
    val progressPct: Double,
    val downloadSpeed: Long,
    val uploadSpeed: Long,
    val seeds: Int,
    val peers: Int,
    val etaText: String,
    val ratio: Double,
    val seedTimeText: String,
    val state: String,
) {
    val canCancelPriority: Boolean
        get() = catalogId != null && fileIndices.isNotEmpty()
}

@Immutable
data class RedumpImporterUiState(
    val isConfigured: Boolean = false,
    val isConnected: Boolean = false,
    val baseUrl: String = "",
    val tailscaleUrl: String = "",
    val trustSelfSigned: Boolean = false,
    val hasStoredToken: Boolean = false,
    val username: String = "",
    val role: String = "",
    val permissions: RedumpPermissionsUi = RedumpPermissionsUi(),
    val isTestingConnection: Boolean = false,
    val connectionStatusMessage: String? = null,
    val isUnauthorized: Boolean = false,
    val liveItems: List<RedumpLiveQueueItemUi> = emptyList(),
    val isLiveLoading: Boolean = false,
    val isLiveRefreshing: Boolean = false,
    val liveError: String? = null,
    val catalogs: List<RedumpCatalogDto> = emptyList(),
    val availableSystems: List<String> = emptyList(),
    val browseItems: List<RedumpCatalogGameDto> = emptyList(),
    val browseQuery: String = "",
    val browseSystem: String = "",
    val browseStatus: String = "",
    val browseLetter: String = "",
    val browsePage: Int = 1,
    val browseTotalPages: Int = 1,
    val browseTotalItems: Int = 0,
    val isBrowseLoading: Boolean = false,
    val browseError: String? = null,
    val trashItems: List<RedumpTrashItemDto> = emptyList(),
    val isTrashLoading: Boolean = false,
    val trashError: String? = null,
    val busyActionKey: String? = null,
    val actionMessage: String? = null,
    val actionError: String? = null,
) {
    val visibleSubTabs: List<DownloadsSubTab>
        get() = resolveVisibleDownloadsSubTabs(isConfigured, canViewTrash = permissions.canViewTrash)

    val activeDownloadCount: Int
        get() = liveItems.count { it.kind == RedumpLiveItemKind.ACTIVE_DOWNLOAD || it.kind == RedumpLiveItemKind.IMPORTING }

    val seedingCount: Int
        get() = liveItems.count { it.kind == RedumpLiveItemKind.SEEDING }
}

fun resolveRedumpPermissions(user: RedumpUserDto?): RedumpPermissionsUi {
    if (user == null) return RedumpPermissionsUi()
    val isAdmin = user.role.equals("admin", ignoreCase = true)
    val perms = user.permissions
    val canDownload = isAdmin || perms["download_games"] == true
    val canEmptyTrash = isAdmin || perms["empty_trash"] == true
    val canViewTrash =
        isAdmin ||
            perms["restore_trash"] == true ||
            canEmptyTrash ||
            perms["delete_own_items"] == true ||
            perms["delete_any_items"] == true
    return RedumpPermissionsUi(
        isAdmin = isAdmin,
        canDownload = canDownload,
        canViewTrash = canViewTrash,
        canEmptyTrash = canEmptyTrash,
    )
}

fun mergeLiveQueueItems(
    live: Map<String, RedumpLiveTorrentDto>,
    queuedGames: List<RedumpCatalogGameDto>,
    catalogs: List<RedumpCatalogDto>,
): List<RedumpLiveQueueItemUi> {
    val catalogByHash = catalogs.associateBy { it.infoHash.lowercase() }
    val queuedByHash = queuedGames.groupBy { it.infoHash.lowercase() }
    val merged =
        buildList {
            for ((rawHash, torrent) in live) {
                val hash = rawHash.lowercase()
                val matchingQueued = queuedByHash[hash].orEmpty()
                val catalog = catalogByHash[hash]
                val kind = classifyLiveItemKind(torrent, matchingQueued.isNotEmpty()) ?: continue
                if (matchingQueued.isNotEmpty() && kind != RedumpLiveItemKind.SEEDING) {
                    matchingQueued.forEach { game ->
                        add(buildLiveItemFromGame(hash, torrent, game, kind))
                    }
                } else {
                    add(buildLiveItemFromTorrent(hash, torrent, catalog, kind))
                }
            }
        }
    return merged.sortedWith(compareBy<RedumpLiveQueueItemUi> { it.kind.ordinal }.thenBy { it.title.lowercase() })
}

private fun classifyLiveItemKind(
    torrent: RedumpLiveTorrentDto,
    hasQueuedGames: Boolean,
): RedumpLiveItemKind? =
    when {
        RedumpRepository.isImportingAt100(torrent, isQueuedInCatalog = hasQueuedGames) -> RedumpLiveItemKind.IMPORTING
        RedumpRepository.isActivelyDownloading(torrent) -> RedumpLiveItemKind.ACTIVE_DOWNLOAD
        RedumpRepository.isSeedingState(torrent.state) -> RedumpLiveItemKind.SEEDING
        hasQueuedGames -> RedumpLiveItemKind.ACTIVE_DOWNLOAD
        else -> null
    }

private fun buildLiveItemFromGame(
    hash: String,
    torrent: RedumpLiveTorrentDto,
    game: RedumpCatalogGameDto,
    kind: RedumpLiveItemKind,
): RedumpLiveQueueItemUi =
    RedumpLiveQueueItemUi(
        infoHash = hash,
        title = game.gameGroup.ifBlank { torrent.name },
        systemSlug = game.systemSlug,
        catalogId = game.catalogId.takeIf { it > 0 },
        fileIndices = game.fileIndices,
        kind = kind,
        progressPct = torrent.progressPct,
        downloadSpeed = torrent.downloadSpeed,
        uploadSpeed = torrent.uploadSpeed,
        seeds = torrent.seeds,
        peers = torrent.peers,
        etaText = RedumpRepository.formatEta(torrent.etaSeconds),
        ratio = torrent.ratio,
        seedTimeText = RedumpRepository.formatSeedTime(torrent.resolvedSeedingTimeSeconds),
        state = torrent.state,
    )

private fun buildLiveItemFromTorrent(
    hash: String,
    torrent: RedumpLiveTorrentDto,
    catalog: RedumpCatalogDto?,
    kind: RedumpLiveItemKind,
): RedumpLiveQueueItemUi =
    RedumpLiveQueueItemUi(
        infoHash = hash,
        title = catalog?.name?.takeIf { it.isNotBlank() } ?: torrent.name,
        systemSlug = catalog?.systemSlug.orEmpty(),
        catalogId = catalog?.id?.takeIf { it > 0 },
        fileIndices = emptyList(),
        kind = kind,
        progressPct = torrent.progressPct,
        downloadSpeed = torrent.downloadSpeed,
        uploadSpeed = torrent.uploadSpeed,
        seeds = torrent.seeds,
        peers = torrent.peers,
        etaText = RedumpRepository.formatEta(torrent.etaSeconds),
        ratio = torrent.ratio,
        seedTimeText = RedumpRepository.formatSeedTime(torrent.resolvedSeedingTimeSeconds),
        state = torrent.state,
    )
