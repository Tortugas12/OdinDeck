package dev.odindeck.launcher.ui.downloads

enum class DownloadsSubTab(
    val label: String,
    val subtitle: String,
) {
    ROMM("RomM", "RomM → Handheld Downloads"),
    QBITTORRENT("qBittorrent", "redump-importer • Unraid"),
    BROWSE("Browse", "redump-importer • Catalog"),
    TRASH("Trash", "redump-importer • Soft-Deleted"),
    JELLYFIN("Jellyfin", "Jellyfin • Offline Media"),
}

fun resolveVisibleDownloadsSubTabs(
    isRedumpConfigured: Boolean,
    canViewTrash: Boolean,
    showJellyfin: Boolean = false,
): List<DownloadsSubTab> =
    buildList {
        add(DownloadsSubTab.ROMM)
        if (isRedumpConfigured) {
            add(DownloadsSubTab.QBITTORRENT)
            add(DownloadsSubTab.BROWSE)
            if (canViewTrash) add(DownloadsSubTab.TRASH)
        }
        if (showJellyfin) {
            add(DownloadsSubTab.JELLYFIN)
        }
    }

fun sanitizeSelectedDownloadsSubTab(
    selected: DownloadsSubTab,
    visible: List<DownloadsSubTab>,
): DownloadsSubTab = if (selected in visible) selected else visible.firstOrNull() ?: DownloadsSubTab.ROMM
