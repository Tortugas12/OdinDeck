package dev.odindeck.launcher.ui.jellyfin

enum class MediaSubTab(
    val label: String,
) {
    DISCOVER("Discover"),
    MOVIES("Movies"),
    TV_SHOWS("TV Shows"),
}

fun resolveVisibleMediaSubTabs(
    isJellyfinEnabled: Boolean,
    hasLocalMovies: Boolean = false,
    hasLocalTvShows: Boolean = false,
): List<MediaSubTab> =
    if (isJellyfinEnabled) {
        MediaSubTab.entries
    } else {
        buildList {
            if (hasLocalMovies) add(MediaSubTab.MOVIES)
            if (hasLocalTvShows) add(MediaSubTab.TV_SHOWS)
        }
    }

fun sanitizeSelectedMediaSubTab(
    selected: MediaSubTab,
    visible: List<MediaSubTab>,
): MediaSubTab = if (selected in visible) selected else visible.firstOrNull() ?: MediaSubTab.DISCOVER

@androidx.compose.runtime.Composable
internal fun rememberVisibleMediaSubTabs(
    isJellyfinEnabled: Boolean,
    localVideos: List<dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile>,
): List<MediaSubTab> =
    androidx.compose.runtime.remember(isJellyfinEnabled, localVideos) {
        resolveVisibleMediaSubTabs(
            isJellyfinEnabled = isJellyfinEnabled,
            hasLocalMovies =
                localVideos.any {
                    classifyLocalVideo(it) != dev.odindeck.launcher.data.jellyfin.JellyfinMediaType.EPISODE
                },
            hasLocalTvShows =
                localVideos.any {
                    classifyLocalVideo(it) == dev.odindeck.launcher.data.jellyfin.JellyfinMediaType.EPISODE
                },
        )
    }

internal fun hasMediaScreenLocalAccess(
    isJellyfinEnabled: Boolean,
    downloadsState: JellyfinDownloadsUiState,
): Boolean = downloadsState.localVideos.isNotEmpty() || (isJellyfinEnabled && downloadsState.hasAnyDownloadsOrLocalFolder)

@androidx.compose.runtime.Composable
internal fun rememberMediaUnifiedCatalog(
    effectiveConnected: Boolean,
    libraryState: JellyfinLibraryUiState,
    localVideos: List<dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile>,
): UnifiedMediaCatalog =
    androidx.compose.runtime.remember(effectiveConnected, libraryState.movies, libraryState.tvShows, localVideos) {
        buildUnifiedMediaCatalog(
            streamingMovies = if (effectiveConnected) libraryState.movies else emptyList(),
            streamingShows = if (effectiveConnected) libraryState.tvShows else emptyList(),
            localVideos = localVideos,
        )
    }
